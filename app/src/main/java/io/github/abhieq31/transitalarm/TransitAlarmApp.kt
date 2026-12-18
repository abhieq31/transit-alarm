package io.github.abhieq31.transitalarm

import android.app.Application
import io.github.abhieq31.transitalarm.data.AlarmRepository
import io.github.abhieq31.transitalarm.service.Notifications
import org.osmdroid.config.Configuration
import java.io.File

class TransitAlarmApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AlarmRepository.init(this)
        Notifications.createChannels(this)

        // Tune osmdroid for fast parallel tile loads, 7-day cache reuse, minimal storage,
        // no redirects, and private app-only caching (zero storage permissions needed).
        Configuration.getInstance().apply {
            userAgentValue = "TransitAlarm/${BuildConfig.VERSION_NAME} (+https://github.com/abhieq31/transit-alarm)"
            osmdroidBasePath = File(filesDir, "osmdroid")
            osmdroidTileCache = File(cacheDir, "osmdroid-tiles")
            tileDownloadThreads = 4.toShort()
            tileFileSystemThreads = 4.toShort()
            tileDownloadMaxQueueSize = 24.toShort()
            cacheMapTileCount = 36.toShort()
            cacheMapTileOvershoot = 16.toShort()
            tileFileSystemCacheMaxBytes = 64L * 1024 * 1024
            tileFileSystemCacheTrimBytes = 48L * 1024 * 1024
            expirationExtendedDuration = 7L * 24 * 60 * 60 * 1000L
            isMapTileDownloaderFollowRedirects = false
            isDebugMode = false
            isDebugMapView = false
            isDebugTileProviders = false
            isDebugMapTileDownloader = false
        }
    }
}
