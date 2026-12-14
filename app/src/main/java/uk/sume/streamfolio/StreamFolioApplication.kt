package uk.sume.streamfolio

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import okhttp3.OkHttpClient
import uk.sume.streamfolio.data.network.HttpsRedirectInterceptor
import uk.sume.streamfolio.data.network.ResponseSizeLimitInterceptor
import uk.sume.streamfolio.data.network.SsrfProtectionInterceptor
import uk.sume.streamfolio.data.network.SsrfSafeDns
import uk.sume.streamfolio.data.network.UserAgentFallbackInterceptor

class StreamFolioApplication : Application(), ImageLoaderFactory {

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .crossfade(true)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(100L * 1024 * 1024)
                    .build()
            }
            .okHttpClient {
                OkHttpClient.Builder()
                    .addInterceptor(ResponseSizeLimitInterceptor(ResponseSizeLimitInterceptor.MAX_IMAGE_BYTES))
                    // Feed-supplied image URLs must not reach internal addresses (incl. via redirects).
                    .dns(SsrfSafeDns())
                    .addNetworkInterceptor(SsrfProtectionInterceptor())
                    .addNetworkInterceptor(HttpsRedirectInterceptor())
                    .addInterceptor { chain ->
                        val request = chain.request().newBuilder()
                            .header(
                                "User-Agent",
                                "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                            )
                            .build()
                        chain.proceed(request)
                    }
                    .addInterceptor(
                        UserAgentFallbackInterceptor(
                            UserAgentFallbackInterceptor.appUserAgent(
                                runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull()
                            )
                        )
                    )
                    .build()
            }
            .build()
    }
}
