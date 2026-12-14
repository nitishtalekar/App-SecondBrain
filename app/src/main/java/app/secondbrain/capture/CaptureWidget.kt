package app.secondbrain.capture

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import app.secondbrain.R

/** Opens the quick capture sheet over whatever is on screen. */
fun quickCaptureIntent(context: Context): PendingIntent = PendingIntent.getActivity(
    context,
    0,
    Intent(context, QuickCaptureActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

/** A bar on the home screen that looks like a text box. It shows nothing that was saved. */
class CaptureWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.widget_capture)
        views.setOnClickPendingIntent(R.id.widget_root, quickCaptureIntent(context))
        ids.forEach { manager.updateAppWidget(it, views) }
    }
}
