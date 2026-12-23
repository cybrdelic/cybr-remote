package com.cybrdelic.antigravity

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.cybrdelic.antigravity.core.model.ConversationItem

/** Home-screen widget showing live/recent chats plus quick New Chat & Voice launch buttons. */
class CybrWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val app = context.applicationContext as? CybrApplication
        val feed = app?.container?.conversationRepository?.feed?.value
        val items = feed?.conversations.orEmpty()
        appWidgetIds.forEach { id ->
            updateOne(context, appWidgetManager, id, items)
        }
    }

    companion object {
        fun refreshAll(context: Context, items: List<ConversationItem>) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, CybrWidgetProvider::class.java))
            ids.forEach { id -> updateOne(context, mgr, id, items) }
        }

        private fun updateOne(
            context: Context,
            mgr: AppWidgetManager,
            widgetId: Int,
            items: List<ConversationItem>,
        ) {
            val views = RemoteViews(context.packageName, R.layout.cybr_widget)
            val running = items.count { it.isRunning }
            val waiting = items.count { it.isWaiting }
            val status = when {
                waiting > 0 -> "$waiting waiting"
                running > 0 -> "$running live"
                items.isNotEmpty() -> "${items.size} chats"
                else -> "Ready"
            }
            views.setTextViewText(R.id.widget_status, status)

            val first = items.firstOrNull()
            if (first != null) {
                views.setTextViewText(R.id.widget_row_1_title, first.displayTitle())
                views.setTextViewText(R.id.widget_row_1_sub, first.displayPreview().ifEmpty { first.providerLabel })
                views.setOnClickPendingIntent(R.id.widget_row_1, openConvIntent(context, first.id, 101))
            } else {
                views.setOnClickPendingIntent(R.id.widget_row_1, openConvIntent(context, "", 101))
            }

            val second = items.getOrNull(1)
            if (second != null) {
                views.setViewVisibility(R.id.widget_row_2, View.VISIBLE)
                views.setTextViewText(R.id.widget_row_2_title, second.displayTitle())
                views.setTextViewText(R.id.widget_row_2_sub, second.displayPreview().ifEmpty { second.providerLabel })
                views.setOnClickPendingIntent(R.id.widget_row_2, openConvIntent(context, second.id, 102))
            } else {
                views.setViewVisibility(R.id.widget_row_2, View.GONE)
            }

            views.setOnClickPendingIntent(
                R.id.widget_btn_new,
                PendingIntent.getActivity(
                    context,
                    103,
                    Intent(context, MainActivity::class.java).apply {
                        putExtra(MainActivity.EXTRA_NEW_CHAT, true)
                        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    },
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_voice,
                PendingIntent.getActivity(
                    context,
                    104,
                    Intent(context, MainActivity::class.java).apply {
                        putExtra(MainActivity.EXTRA_VOICE, true)
                        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    },
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            mgr.updateAppWidget(widgetId, views)
        }

        private fun openConvIntent(context: Context, convId: String, reqCode: Int): PendingIntent =
            PendingIntent.getActivity(
                context,
                reqCode,
                Intent(context, MainActivity::class.java).apply {
                    if (convId.isNotEmpty()) putExtra(MainActivity.EXTRA_CONV_ID, convId)
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
    }
}
