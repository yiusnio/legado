package io.legado.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import io.legado.app.help.config.ThemeSchedule

class ThemeScheduleReceiver : BroadcastReceiver() {
    val filter = IntentFilter().apply {
        addAction(Intent.ACTION_TIME_TICK)
        addAction(Intent.ACTION_TIME_CHANGED)
        addAction(Intent.ACTION_TIMEZONE_CHANGED)
        addAction(Intent.ACTION_DATE_CHANGED)
    }

    @Suppress("UNUSED_PARAMETER")
    override fun onReceive(context: Context, intent: Intent) {
        ThemeSchedule.refresh(context)
    }
}
