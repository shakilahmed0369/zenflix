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
import javax.inject.Singleton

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
            val session = PlaybackRequestContext.current()
            val isSessionHost = session != null && host.equals(session.host, ignoreCase = true)
            val rewrittenUrl = PlaybackRequestContext.applyToken(original.url)

            val builder = original.newBuilder()
                .url(rewrittenUrl)
                .header("User-Agent", ZenflixHttpConfig.USER_AGENT)
                .header("Accept-Language", "en-US,en;q=0.9")

            if (original.header("Referer") == null) {
                val referer = when {
                    isSessionHost && session?.referer != null -> session.referer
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
}
