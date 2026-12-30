package com.yashpandit.eventradar.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.yashpandit.eventradar.MainActivity
import com.yashpandit.eventradar.R
import com.yashpandit.eventradar.data.RadarLogic
import com.yashpandit.eventradar.data.RadarRepository
import com.yashpandit.eventradar.reminders.ReminderScheduler
import com.yashpandit.eventradar.ui.components.formatDisplayDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** P3 #20: Native zero-dependency home-screen widget displaying the next 3 upcoming deadlines. */
class DeadlineWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, widgetIds: IntArray) {
        val pending = goAsync()
        val appCtx = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                renderWidgets(appCtx, manager, widgetIds)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        fun updateAll(context: Context) {
            val appCtx = context.applicationContext
            val mgr = AppWidgetManager.getInstance(appCtx)
            val ids = mgr.getAppWidgetIds(ComponentName(appCtx, DeadlineWidgetProvider::class.java))
            if (ids.isEmpty()) return
            CoroutineScope(Dispatchers.IO).launch {
                renderWidgets(appCtx, mgr, ids)
            }
        }

        private suspend fun renderWidgets(
            context: Context,
            manager: AppWidgetManager,
            widgetIds: IntArray
        ) {
            val repo = RadarRepository(context)
            val today = LocalDate.now(ZoneId.of("Asia/Kolkata"))
            val useCache = repo.rememberDevice && repo.hasSession()
            val events = if (useCache) repo.loadCachedEvents() else emptyList()
            val internships = if (useCache) repo.loadCachedInternships() else emptyList()

            data class Row(val date: LocalDate, val text: String, val openKind: String, val openId: String)
            val upcoming = buildList {
                events.forEach { ev ->
                    val d = RadarLogic.eventActionDate(ev, today) ?: return@forEach
                    val label = if (RadarLogic.parseLocalDate(ev.deadline) == null) "Starts" else "Event"
                    add(Row(d, "${formatDisplayDate(d)} · $label · ${ev.name}", "event", ev.eventId))
                }
                internships.forEach { item ->
                    val d = RadarLogic.internshipActionDate(item, today) ?: return@forEach
                    add(Row(d, "${formatDisplayDate(d)} · Intern · ${item.company}", "internship", item.internshipId))
                }
            }.sortedBy { it.date }.take(3)

            val rootIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val rootPi = PendingIntent.getActivity(
                context, 9000, rootIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val itemViewIds = listOf(R.id.widget_item_1, R.id.widget_item_2, R.id.widget_item_3)

            for (id in widgetIds) {
                val rv = RemoteViews(context.packageName, R.layout.widget_deadlines)
                rv.setOnClickPendingIntent(R.id.widget_root, rootPi)
                itemViewIds.forEachIndexed { idx, viewId ->
                    val row = upcoming.getOrNull(idx)
                    val label = when {
                        row != null -> row.text
                        idx == 0 -> "No upcoming deadlines cached."
                        else -> ""
                    }
                    rv.setTextViewText(viewId, label)
                    if (row != null) {
                        val rowIntent = Intent(context, MainActivity::class.java).apply {
                            action = "com.yashpandit.eventradar.OPEN_${row.openKind}_${row.openId}"
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            putExtra(ReminderScheduler.EXTRA_OPEN_KIND, row.openKind)
                            putExtra(ReminderScheduler.EXTRA_OPEN_ID, row.openId)
                        }
                        val rowPi = PendingIntent.getActivity(
                            context,
                            9100 + idx,
                            rowIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        rv.setOnClickPendingIntent(viewId, rowPi)
                    } else {
                        rv.setOnClickPendingIntent(viewId, rootPi)
                    }
                }
                manager.updateAppWidget(id, rv)
            }
        }
    }
}
