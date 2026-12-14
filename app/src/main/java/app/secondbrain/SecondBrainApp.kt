package app.secondbrain

import android.app.Application
import app.secondbrain.capture.CaptureNotification
import app.secondbrain.data.ItemRepository
import app.secondbrain.data.SettingsRepository
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class SecondBrainApp : Application() {

    @Inject lateinit var items: ItemRepository
    @Inject lateinit var settings: SettingsRepository

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            // Swiping it away or an app update drops the notification; bring it back.
            if (settings.captureNotification.first()) CaptureNotification.show(this@SecondBrainApp)
        }
        appScope.launch { items.catchUp() }
    }
}
