package app.secondbrain.capture

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import app.secondbrain.R
import app.secondbrain.data.ItemRepository
import app.secondbrain.data.SettingsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** An optional quiet notification you can type a thought straight into. It never alerts. */
object CaptureNotification {

    private const val CHANNEL = "capture"
    private const val ID = 1
    const val ACTION_REPLY = "app.secondbrain.CAPTURE_REPLY"
    const val KEY_TEXT = "text"

    fun allowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun show(context: Context, last: String? = null) {
        if (!allowed(context)) return
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Capture", NotificationManager.IMPORTANCE_LOW),
        )
        val reply = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, CaptureReceiver::class.java).setAction(ACTION_REPLY),
            // The system writes the reply into the intent, so it must be mutable.
            PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0),
        )
        val action = NotificationCompat.Action.Builder(R.drawable.ic_tab_add_filled, "Write", reply)
            .addRemoteInput(RemoteInput.Builder(KEY_TEXT).setLabel("What's on your mind?").build())
            .setAllowGeneratedReplies(false)
            .build()
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_tab_brain_filled)
            .setContentTitle("Second Brain")
            .setContentText(last ?: "Add a thought")
            .setContentIntent(quickCaptureIntent(context))
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .addAction(action)
            .build()
        NotificationManagerCompat.from(context).notify(ID, notification)
    }

    fun hide(context: Context) = NotificationManagerCompat.from(context).cancel(ID)
}

/** Saves what was typed into the notification, and puts it back after a restart. */
class CaptureReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun items(): ItemRepository
        fun settings(): SettingsRepository
    }

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val words = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(CaptureNotification.KEY_TEXT)?.toString()
        val deps = EntryPointAccessors.fromApplication(app, Dependencies::class.java)
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                if (!deps.settings().captureNotification.first()) return@launch
                if (intent.action != CaptureNotification.ACTION_REPLY || words.isNullOrBlank()) {
                    CaptureNotification.show(app)
                    return@launch
                }
                val saved = runCatching { deps.items().capture(words, deps.settings().splitThoughts.first()) }.isSuccess
                // Posting again also ends the reply box's spinner.
                CaptureNotification.show(app, if (saved) "Saved. Add another." else "Couldn't save: $words")
            } finally {
                pending.finish()
            }
        }
    }
}
