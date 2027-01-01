package com.movpn.app.ui

import java.util.Locale

fun formatBytes(bytes: Long): String {
    val b = bytes.coerceAtLeast(0L)
    val kb = b / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
        else -> "$b B"
    }
}

fun formatSpeed(bps: Long): String {
    val kb = bps.coerceAtLeast(0L) / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1.0 -> String.format(Locale.US, "%.2f MB/s", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB/s", kb)
        else -> "$bps B/s"
    }
}

fun formatDuration(elapsedMs: Long): String {
    val sec = (elapsedMs.coerceAtLeast(0L) / 1000L)
    val h = sec / 3600L
    val m = (sec % 3600L) / 60L
    val s = sec % 60L
    return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
}
