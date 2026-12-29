package com.zenflix.core.network.anime

import com.zenflix.core.model.AnimeAudio
import com.zenflix.core.model.AnimeMetadataInfo
import com.zenflix.core.model.AnimeProviderBackend
import com.zenflix.core.model.AnimeProviderCatalog
import com.zenflix.core.model.AnimeResolvedStream
import com.zenflix.core.model.AnimeStreamKind
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AnimeProviderRegistry @Inject constructor(
    private val aniListClient: AniListMetadataClient,
    private val miruroService: MiruroCatalogService,
    private val aniPm: AniPmProvider,
    private val aniChan: AniChanProvider,
    private val zoko: ZokoProvider,
    private val aniDbApp: AniDbAppProvider,
    private val animeOnsen: AnimeOnsenProvider,
    private val kaa: KickAssAnimeProvider,
    private val uniqueStream: UniqueStreamProvider,
    private val animeHeaven: AnimeHeavenProvider,
    private val aniZone: AniZoneProvider,
    private val animeGg: AnimeGgProvider,
    private val aniNeko: AniNekoProvider,
    private val animeKai: AnimeKaiProvider,
    private val xfdm: XfdmProvider,
    private val animeAv1: AnimeAv1Provider,
    private val aniKoto: AniKotoProvider,
    private val twoDhive: TwoDhiveProvider,
    private val rareAnimes: RareAnimesProvider,
    private val animeDekho: AnimeDekhoProvider,
    private val toonHub: ToonHubProvider,
    private val animekhor: AnimekhorProvider,
    private val kartoons: KartoonsProvider,
    private val rift: RiftProvider,
    private val allAnime: AllAnimeProvider,
    private val hentaiHaven: HentaiHavenProvider,
    private val hStream: HStreamProvider,
    private val onePace: OnePaceProvider,
    private val pahe: PaheProvider,
    private val reanime: ReanimeProvider,
    private val hanime: HanimeProvider
) {
    private val anivexaMap: Map<String, AnimeSourceProvider> = listOf(
        aniPm, aniChan, zoko, aniDbApp, animeOnsen, kaa, uniqueStream,
        animeHeaven, aniZone, animeGg, aniNeko, animeKai, xfdm, animeAv1,
        aniKoto, twoDhive, rareAnimes, animeDekho, toonHub, animekhor,
        kartoons, rift, allAnime, hentaiHaven, hStream, pahe, reanime, hanime
    ).associateBy { it.id }

    private data class CacheEntry(val streams: List<AnimeResolvedStream>, val cachedAtMs: Long)
    private val streamCache = ConcurrentHashMap<String, CacheEntry>()

    suspend fun resolveForTitle(
        titleId: String,
        fallbackTitle: String?,
        episode: Int,
        preferDub: Boolean,
        preferredSubLang: String,
        disabledProviders: Set<String>,
        preferredProviderId: String?,
        allowAdult: Boolean,
        isLowRam: Boolean,
        kartoonsToken: String,
        riftFirebaseApiKey: String
    ): List<AnimeResolvedStream> = coroutineScope {
        val requestedAudio = if (preferDub) AnimeAudio.DUB else AnimeAudio.SUB

        // Special title-bound route: One Pace
        if (titleId == OnePaceProvider.SYNTHETIC_ID) {
            val meta = AnimeMetadataInfo(
                anilistId = -1_000_000_000,
                romajiTitle = "One Pace",
                englishTitle = "One Pace"
            )
            val ctx = AnimeResolveContext(meta, episode, requestedAudio, isTv = isLowRam)
            val streams = withTimeoutOrNull(12_000L) {
                runCatching { onePace.resolve(ctx) }.getOrDefault(emptyList())
            }.orEmpty()
            return@coroutineScope sortStreams(streams, requestedAudio, preferredProviderId, preferredSubLang)
        }

        val anilistId = titleId.removePrefix("al").toIntOrNull() ?: return@coroutineScope emptyList()
        val metadata = aniListClient.getAnimeMetadata(anilistId, fallbackTitle)

        // Filter providers according to user settings, adult opt-in, and country rules
        val eligible = AnimeProviderCatalog.eligibleGeneralProviders(
            disabledIds = disabledProviders,
            allowAdult = allowAdult,
            countryOfOrigin = metadata.countryOfOrigin
        )
        if (eligible.isEmpty()) return@coroutineScope emptyList()

        val ctx = AnimeResolveContext(
            metadata = metadata,
            episode = episode,
            requestedAudio = requestedAudio,
            isTv = isLowRam,
            kartoonsToken = kartoonsToken,
            riftFirebaseApiKey = riftFirebaseApiKey
        )

        val miruroIds = eligible.filter { it.backend == AnimeProviderBackend.MIRURO }.map { it.id }.toSet()
        val anivexaEligible = eligible.filter { it.backend == AnimeProviderBackend.ANIVEXA }

        val miruroDeferred = async {
            if (miruroIds.isEmpty()) return@async emptyList()
            val key = "miruro:$anilistId:$episode"
            val now = System.currentTimeMillis()
            streamCache[key]?.takeIf { now - it.cachedAtMs < CACHE_TTL_MS }?.let { return@async it.streams }
            val resolved = withTimeoutOrNull(15_000L) {
                runCatching {
                    miruroService.resolveForProviders(miruroIds, anilistId, episode).values.flatten()
                }.getOrDefault(emptyList())
            }.orEmpty()
            if (resolved.isNotEmpty()) streamCache[key] = CacheEntry(resolved, now)
            resolved
        }

        val semaphore = Semaphore(if (isLowRam) 2 else 5)
        val anivexaDeferreds = anivexaEligible.map { desc ->
            async {
                val provider = anivexaMap[desc.id] ?: return@async emptyList()
                val cacheKey = "${desc.id}:$anilistId:$episode"
                val now = System.currentTimeMillis()
                if (!desc.shortLivedUrls) {
                    streamCache[cacheKey]?.takeIf { now - it.cachedAtMs < CACHE_TTL_MS }?.let {
                        return@async it.streams
                    }
                }
                val timeoutMs = if (desc.requiresWebView) 18_000L else 12_000L
                val streams = semaphore.withPermit {
                    withTimeoutOrNull(timeoutMs) {
                        runCatching { provider.resolve(ctx) }.getOrDefault(emptyList())
                    }.orEmpty()
                }
                if (streams.isNotEmpty() && !desc.shortLivedUrls) {
                    streamCache[cacheKey] = CacheEntry(streams, now)
                }
                streams
            }
        }

        val allStreams = miruroDeferred.await() + anivexaDeferreds.awaitAll().flatten()
        sortStreams(allStreams, requestedAudio, preferredProviderId, preferredSubLang)
    }

    private fun sortStreams(
        streams: List<AnimeResolvedStream>,
        requestedAudio: AnimeAudio,
        preferredProviderId: String?,
        preferredSubLang: String
    ): List<AnimeResolvedStream> {
        if (streams.isEmpty()) return emptyList()
        val langName = languageNameForCode(preferredSubLang)
        return streams.sortedWith(
            compareBy<AnimeResolvedStream>(
                // 1. User's preferred provider first (if set)
                { !(preferredProviderId != null && it.providerId.equals(preferredProviderId, true)) },
                // 2. Requested audio (Sub vs Dub)
                { it.audio != requestedAudio },
                // 3. Language gating: declared non-English languages (Spanish/Hindi/Arabic) only lead if requested
                {
                    val decl = it.language ?: AnimeProviderCatalog.find(it.providerId)?.declaredLanguage
                    decl != null && !decl.equals(langName, ignoreCase = true)
                },
                // 4. Native direct streams (HLS/DASH/MP4) ahead of Embed WebViews
                { it.kind == AnimeStreamKind.EMBED },
                // 5. Fast / editorial priority rank
                { AnimeProviderCatalog.find(it.providerId)?.defaultPriorityRank ?: Int.MAX_VALUE }
            )
        ).mapIndexed { index, s ->
            s.copy(isRecommended = index == 0)
        }
    }

    private fun languageNameForCode(code: String): String = when (code.lowercase()) {
        "es" -> "Spanish"
        "hi" -> "Hindi"
        "ar" -> "Arabic"
        "en" -> "English"
        else -> code
    }

    private companion object {
        const val CACHE_TTL_MS = 10L * 60_000L
    }
}
