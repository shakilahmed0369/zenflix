package com.zenflix.core.network.di

import android.content.Context
import com.zenflix.core.network.PlaybackRequestContext
import com.zenflix.core.network.VidSrcApiClient
import com.zenflix.core.network.WebViewCookieJar
import com.zenflix.core.network.ZenflixHttpConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AnimeOkHttp

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class MangaOkHttp

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ImageOkHttp

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        encodeDefaults = true
    }

    @Provides
    @Singleton
    fun provideOkHttpClient(@ApplicationContext context: Context): OkHttpClient {
        val cacheDir = File(context.cacheDir, "http_cache")
        val cache = Cache(cacheDir, 32L * 1024L * 1024L) // 32 MB lightweight HTTP cache

        val headerInterceptor = Interceptor { chain ->
            val original = chain.request()
            val host = original.url.host.lowercase()
            val isPlatformHost =
                host == "fli.cx" || host.endsWith(".fli.cx") ||
                    host.contains("beamcube") || host.contains("starlantern") || host.contains("rentasolarpanel") ||
                    host.contains("ani.pm") || host.contains("settlar") ||
                    host.contains("themoviedb.org") || host.contains("tmdb.org") ||
                    host.contains("anilist.co") ||
                    VidSrcApiClient.isVidSrcHost(host) ||
                    host.contains("github")
            val activeSession = PlaybackRequestContext.current()?.takeIf { s ->
                host.equals(s.host, ignoreCase = true) || !isPlatformHost
            }
            val rewrittenUrl = PlaybackRequestContext.applyToken(original.url)

            val builder = original.newBuilder()
                .url(rewrittenUrl)
                .header("Accept-Language", "en-US,en;q=0.9")
            if (original.header("User-Agent") == null) {
                builder.header("User-Agent", ZenflixHttpConfig.USER_AGENT)
            }

            if (activeSession != null) {
                activeSession.extraHeaders.forEach { (name, value) ->
                    if (original.header(name) == null) {
                        builder.header(name, value)
                    }
                }
            }

            if (original.header("Referer") == null) {
                val referer = when {
                    activeSession?.referer != null -> activeSession.referer
                    activeSession?.noDefaultReferer == true -> null
                    host.contains("beamcube") || host.contains("starlantern") || host.contains("rentasolarpanel") ->
                        "https://embed.beamcube.top/"
                    host.contains("ani.pm") || host.contains("settlar") ->
                        "https://ani.pm/"
                    VidSrcApiClient.isVidSrcHost(host) ->
                        "https://vidsrc.sh/"
                    host.contains("github") -> null
                    else -> "https://fli.cx/"
                }
                if (referer != null) {
                    builder.header("Referer", referer)
                }
            }
            chain.proceed(builder.build())
        }

        return OkHttpClient.Builder()
            .cache(cache)
            .cookieJar(WebViewCookieJar())
            .addInterceptor(headerInterceptor)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    @Provides
    @Singleton
    @AnimeOkHttp
    fun provideAnimeOkHttpClient(@ApplicationContext context: Context): OkHttpClient {
        val cacheDir = File(context.cacheDir, "anime_http_cache")
        val cache = Cache(cacheDir, 16L * 1024L * 1024L)
        return OkHttpClient.Builder()
            .cache(cache)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    @Provides
    @Singleton
    @MangaOkHttp
    fun provideMangaOkHttpClient(@ApplicationContext context: Context): OkHttpClient {
        val cacheDir = File(context.cacheDir, "manga_http_cache")
        val cache = Cache(cacheDir, 16L * 1024L * 1024L)
        return OkHttpClient.Builder()
            .cache(cache)
            .cookieJar(WebViewCookieJar())
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    @Provides
    @Singleton
    @ImageOkHttp
    fun provideImageOkHttpClient(@ApplicationContext context: Context): OkHttpClient {
        val cacheDir = File(context.cacheDir, "image_http_cache")
        val cache = Cache(cacheDir, 32L * 1024L * 1024L)
        val headerInterceptor = Interceptor { chain ->
            val original = chain.request()
            val builder = original.newBuilder()
                .header("Accept-Language", "en-US,en;q=0.9")
            if (original.header("User-Agent") == null) {
                builder.header("User-Agent", ZenflixHttpConfig.USER_AGENT)
            }
            chain.proceed(builder.build())
        }
        return OkHttpClient.Builder()
            .cache(cache)
            .cookieJar(WebViewCookieJar())
            .addInterceptor(headerInterceptor)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
