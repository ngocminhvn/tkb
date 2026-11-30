package com.sv.tnu.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.RemoteViews
import com.sv.tnu.MainActivity
import com.sv.tnu.R
import com.sv.tnu.data.AuthStore
import com.sv.tnu.rust.RustScheduleCore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class NextLessonWidgetProvider : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REFRESH, Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> onUpdate(
                context, AppWidgetManager.getInstance(context), widgetIds(context),
            )
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                updateMutex.withLock {
                    val ids = widgetIds(context)
                    if (ids.isEmpty()) return@withLock
                    val db = context.getDatabasePath("tkb.db")
                    val now = System.currentTimeMillis()
                    val lesson = if (db.exists() && AuthStore(context).isLoggedIn) RustScheduleCore.nextWidgetLesson(db.absolutePath, now) else null
                    val views = RemoteViews(context.packageName, R.layout.widget_next_lesson)
                    views.setTextViewText(R.id.next_lesson_name, lesson?.title ?: context.getString(R.string.no_next_lesson))
                    views.setTextViewText(R.id.next_lesson_details, lesson?.details.orEmpty())
                    views.setOnClickPendingIntent(R.id.next_lesson_root, PendingIntent.getActivity(
                        context, 0, Intent(context, MainActivity::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ))
                    manager.updateAppWidget(ids, views)
                    val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                    val action = refreshIntent(context)
                    alarm.cancel(action)
                    lesson?.let { alarm.set(AlarmManager.RTC, it.startsAt, action) }
                }
            } catch (error: RuntimeException) {
                Log.w("NextLessonWidget", "Could not refresh next lesson", error)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onDisabled(context: Context) {
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarm.cancel(refreshIntent(context))
    }

    companion object {
        private const val ACTION_REFRESH = "com.sv.tnu.widget.REFRESH_NEXT_LESSON"
        private val updateMutex = Mutex()

        private fun widgetIds(context: Context) = AppWidgetManager.getInstance(context)
            .getAppWidgetIds(ComponentName(context, NextLessonWidgetProvider::class.java))

        private fun intent(context: Context) = Intent(context, NextLessonWidgetProvider::class.java).setAction(ACTION_REFRESH)

        private fun refreshIntent(context: Context) = PendingIntent.getBroadcast(
            context, 0, intent(context), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        fun requestUpdate(context: Context) {
            if (widgetIds(context).isNotEmpty()) context.sendBroadcast(intent(context))
        }
    }
}
