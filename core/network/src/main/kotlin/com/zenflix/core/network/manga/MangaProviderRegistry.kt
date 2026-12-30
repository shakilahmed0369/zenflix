package com.zenflix.core.network.manga

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Holds every supported manga provider instance. All aggregating calls go through
 * [com.zenflix.core.data.MangaRepository], which resolves providers by descriptor id.
 */
@Singleton
class MangaProviderRegistry @Inject constructor(
    mangaDex: MangaDexProvider,
    comix: ComixProvider,
    asuraScans: AsuraScansProvider,
    weebCentral: WeebCentralProvider,
    mangaPill: MangaPillProvider,
    mangaRead: MangaReadProvider
) {
    private val providers: Map<String, MangaSourceProvider> = listOf(
        mangaDex,
        comix,
        asuraScans,
        weebCentral,
        mangaPill,
        mangaRead
    ).associateBy { it.id.lowercase() }

    fun find(id: String): MangaSourceProvider? = providers[id.lowercase()]

    fun all(): List<MangaSourceProvider> = providers.values.toList()
}
