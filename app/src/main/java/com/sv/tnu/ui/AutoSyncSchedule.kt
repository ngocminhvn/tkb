package com.sv.tnu.ui

import com.sv.tnu.rust.RustScheduleCore

internal const val SYNC_DAY_MILLIS = 24L * 60 * 60 * 1000
private val syncRetryMinutes = listOf(5L, 15L, 30L)

internal data class AutoSyncSchedule(val startedAt: Long = 0, val retryAt: Long = 0, val retries: Int = 0) {
    fun delayMillis(now: Long, daily: Boolean): Long {
        if (startedAt == 0L || startedAt > now) return 0
        val regular = if (daily) RustScheduleCore.nextVietnamAutoSyncDelay(now, startedAt)
            else (startedAt + SYNC_DAY_MILLIS - now).coerceAtLeast(0)
        return if (retryAt == 0L) regular else minOf(regular, (retryAt - now).coerceAtLeast(0))
    }

    fun begin(now: Long, daily: Boolean): AutoSyncSchedule {
        val regularDue = startedAt == 0L || startedAt > now ||
            if (daily) RustScheduleCore.shouldAutoRefresh(now, startedAt) else now - startedAt >= SYNC_DAY_MILLIS
        return if (regularDue) AutoSyncSchedule(now) else copy(retryAt = 0, retries = retries + 1)
    }

    fun finish(now: Long, success: Boolean): AutoSyncSchedule =
        copy(retryAt = if (success) 0 else syncRetryMinutes.getOrNull(retries)?.let { now + it * 60_000 } ?: 0)

    fun encode(): String = "$startedAt,$retryAt,$retries"

    companion object {
        fun decode(value: String): AutoSyncSchedule {
            val parts = value.split(',').mapNotNull(String::toLongOrNull)
            return if (parts.size == 3 && parts[2] in 0..3) AutoSyncSchedule(parts[0], parts[1], parts[2].toInt())
                else AutoSyncSchedule()
        }
    }
}
