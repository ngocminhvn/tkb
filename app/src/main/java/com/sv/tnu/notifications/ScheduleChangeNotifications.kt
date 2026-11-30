package com.sv.tnu.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.sv.tnu.MainActivity

internal object ScheduleChangeNotifications {
    private const val CHANNEL = "schedule_changes"

    @SuppressLint("MissingPermission")
    fun post(context: Context, semester: Int, midterm: Boolean?, flags: Int) {
        if (flags == 0 || Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val type = when (midterm) {
            true -> "Lịch thi giữa kỳ"
            false -> "Lịch thi cuối kỳ"
            null -> "Lịch học"
        }
        val changes = buildList {
            if (flags and 1 != 0) add("có buổi mới")
            if (flags and 2 != 0) add("có buổi thay đổi")
            if (flags and 4 != 0) add("có buổi hủy hoặc hoãn")
        }
        val openApp = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("$type · HK $semester")
            .setContentText(changes.joinToString(", ").replaceFirstChar { it.uppercase() })
            .setContentIntent(openApp)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                manager.createNotificationChannel(NotificationChannel(CHANNEL, "Thay đổi lịch", NotificationManager.IMPORTANCE_DEFAULT))
            }
            manager.notify("$type:$semester", 0, notification)
        } catch (error: RuntimeException) {
            Log.w("ScheduleChanges", "Could not post schedule change", error)
        }
    }
}
