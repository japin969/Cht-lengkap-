package com.jayra.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.jayra.app.R
import com.jayra.app.ui.component.JayraPlaybackBridge

class JayraMusicWidget : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_jayra_music)
            val title = JayraPlaybackBridge.currentTitle.value.ifBlank { "Jayra Music" }
            val isPlaying = JayraPlaybackBridge.isPlaying.value
            views.setTextViewText(R.id.widget_title, title)
            views.setTextViewText(R.id.widget_play_btn, if (isPlaying) "❚❚" else "▶")

            val toggleIntent = Intent(context, JayraMusicWidget::class.java).apply {
                action = ACTION_TOGGLE
            }
            val pi = PendingIntent.getBroadcast(
                context,
                0,
                toggleIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_play_btn, pi)
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE) {
            JayraPlaybackBridge.onTogglePlayPause?.invoke()
        }
    }

    companion object {
        const val ACTION_TOGGLE = "com.jayra.app.ACTION_WIDGET_TOGGLE"
    }
}
