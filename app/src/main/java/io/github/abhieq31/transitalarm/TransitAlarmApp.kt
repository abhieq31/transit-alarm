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
        // Keep map tiles in private app storage (no storage permission needed) and identify
        // ourselves to OpenStreetMap as their tile usage policy requires.
        Configuration.getInstance().apply {
            userAgentValue = "TransitAlarm/${BuildConfig.VERSION_NAME} (+https://github.com/abhieq31/transit-alarm)"
            osmdroidBasePath = File(filesDir, "osmdroid")
            osmdroidTileCache = File(cacheDir, "osmdroid-tiles")
        }
    }
}
