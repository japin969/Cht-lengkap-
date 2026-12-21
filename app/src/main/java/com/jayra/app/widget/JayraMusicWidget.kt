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
            val title = JayraPlaybackBridge.currentTitle.ifBlank { "Auralys Music" }
            val artist = JayraPlaybackBridge.currentArtist.ifBlank { "YouTube Music" }
            val isPlaying = JayraPlaybackBridge.isPlaying
            views.setTextViewText(R.id.widget_title, title)
            views.setTextViewText(R.id.widget_artist, artist)
            views.setTextViewText(R.id.widget_play_btn, if (isPlaying) "❚❚" else "▶")

            val progress = if (JayraPlaybackBridge.durationMs > 0L) {
                ((JayraPlaybackBridge.positionMs * 100L) / JayraPlaybackBridge.durationMs).toInt().coerceIn(0, 100)
            } else 0
            views.setProgressBar(R.id.widget_progress, 100, progress, false)

            fun actionPendingIntent(action: String, requestCode: Int): PendingIntent {
                val intent = Intent(context, JayraMusicWidget::class.java).apply { this.action = action }
                return PendingIntent.getBroadcast(
                    context,
                    requestCode,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }

            views.setOnClickPendingIntent(R.id.widget_play_btn, actionPendingIntent(ACTION_TOGGLE, 0))
            views.setOnClickPendingIntent(R.id.widget_prev_btn, actionPendingIntent(ACTION_PREV, 1))
            views.setOnClickPendingIntent(R.id.widget_next_btn, actionPendingIntent(ACTION_NEXT, 2))
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_TOGGLE -> JayraPlaybackBridge.onTogglePlayPause?.invoke()
            ACTION_PREV -> JayraPlaybackBridge.onPrev?.invoke()
            ACTION_NEXT -> JayraPlaybackBridge.onNext?.invoke()
        }
    }

    companion object {
        const val ACTION_TOGGLE = "com.jayra.app.ACTION_WIDGET_TOGGLE"
        const val ACTION_PREV = "com.jayra.app.ACTION_WIDGET_PREV"
        const val ACTION_NEXT = "com.jayra.app.ACTION_WIDGET_NEXT"
    }
}
