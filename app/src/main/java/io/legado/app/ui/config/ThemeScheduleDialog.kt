package io.legado.app.ui.config

import android.app.TimePickerDialog
import android.content.Context
import android.text.format.DateFormat
import io.legado.app.R
import io.legado.app.help.config.ThemeSchedule
import io.legado.app.help.config.ThemeSchedulePeriod
import io.legado.app.lib.dialogs.selector
import io.legado.app.utils.toastOnUi
import java.util.UUID

class ThemeScheduleDialog(
    private val context: Context,
    private val onChanged: () -> Unit,
) {
    fun show() {
        val periods = ThemeSchedule.getPeriods().sortedBy { it.startMinute }
        val labels = periods.map(::formatPeriod).toMutableList().apply {
            add(context.getString(R.string.theme_schedule_add))
        }
        context.selector(context.getString(R.string.theme_schedule), labels) { _, index ->
            if (index == periods.size) {
                editPeriod()
            } else {
                showPeriodActions(periods[index])
            }
        }
    }

    private fun showPeriodActions(period: ThemeSchedulePeriod) {
        val actions = listOf(
            context.getString(R.string.edit),
            context.getString(R.string.delete),
        )
        context.selector(context.getString(R.string.theme_schedule_period), actions) { _, index ->
            if (index == 0) {
                editPeriod(period)
            } else {
                ThemeSchedule.remove(period)
                onChanged()
            }
        }
    }

    private fun editPeriod(period: ThemeSchedulePeriod? = null) {
        pickTime(period?.startMinute ?: 22 * 60) { startMinute ->
            pickTime(period?.endMinute ?: 7 * 60) { endMinute ->
                val themeModes = context.resources.getStringArray(R.array.theme_mode).drop(1).take(3)
                context.selector(context.getString(R.string.theme_schedule_choose_theme), themeModes) {
                        _, index ->
                    val updated = ThemeSchedulePeriod(
                        id = period?.id ?: UUID.randomUUID().toString(),
                        startMinute = startMinute,
                        endMinute = endMinute,
                        themeMode = (index + 1).toString(),
                    )
                    if (ThemeSchedule.addOrUpdate(updated)) {
                        onChanged()
                    } else {
                        context.toastOnUi(R.string.theme_schedule_invalid)
                    }
                }
            }
        }
    }

    private fun pickTime(initialMinute: Int, onPicked: (Int) -> Unit) {
        TimePickerDialog(
            context,
            { _, hourOfDay, minute -> onPicked(hourOfDay * 60 + minute) },
            initialMinute / 60,
            initialMinute % 60,
            DateFormat.is24HourFormat(context),
        ).show()
    }

    private fun formatPeriod(period: ThemeSchedulePeriod): String {
        val themeNames = context.resources.getStringArray(R.array.theme_mode)
        return context.getString(
            R.string.theme_schedule_period_summary,
            formatTime(period.startMinute),
            formatTime(period.endMinute),
            themeNames.getOrElse(period.themeMode.toIntOrNull() ?: 1) { themeNames[1] },
        )
    }

    private fun formatTime(totalMinutes: Int): String =
        "%02d:%02d".format(totalMinutes / 60, totalMinutes % 60)
}
