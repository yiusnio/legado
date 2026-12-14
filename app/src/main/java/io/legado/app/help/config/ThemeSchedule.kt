package io.legado.app.help.config

import android.content.Context
import androidx.annotation.Keep
import io.legado.app.R
import io.legado.app.constant.PreferKey
import io.legado.app.help.book.ResourceThemeGeneration
import io.legado.app.utils.GSON
import io.legado.app.utils.fromJsonArray
import io.legado.app.utils.getPrefString
import io.legado.app.utils.isNightMode
import io.legado.app.utils.putPrefString
import io.legado.app.utils.sysConfiguration
import splitties.init.appCtx
import java.util.Calendar
import java.util.UUID

@Keep
data class ThemeSchedulePeriod(
    val id: String = UUID.randomUUID().toString(),
    val startMinute: Int,
    val endMinute: Int,
    val themeMode: String,
)

internal object ThemeScheduleRules {
    const val SYSTEM_MODE = "0"
    const val SCHEDULE_MODE = "4"
    const val OUTSIDE_KEY = "outside"
    private val availableModes = setOf("1", "2", "3")

    data class ActivePeriod(
        val period: ThemeSchedulePeriod,
        val instanceKey: String,
    )

    fun isValid(periods: List<ThemeSchedulePeriod>): Boolean {
        if (periods.map { it.id }.toSet().size != periods.size) return false
        if (periods.any {
                it.id.isBlank() || it.startMinute !in 0 until 1440 ||
                    it.endMinute !in 0 until 1440 || it.startMinute == it.endMinute ||
                    it.themeMode !in availableModes
            }) return false

        val ranges = periods.flatMap { period ->
            if (period.startMinute < period.endMinute) {
                listOf(period.startMinute to period.endMinute)
            } else {
                listOf(period.startMinute to 1440, 0 to period.endMinute)
            }
        }
        return ranges.indices.none { first ->
            (first + 1 until ranges.size).any { second ->
                val (firstStart, firstEnd) = ranges[first]
                val (secondStart, secondEnd) = ranges[second]
                firstStart < secondEnd && secondStart < firstEnd
            }
        }
    }

    fun findActivePeriod(
        periods: List<ThemeSchedulePeriod>,
        minuteOfDay: Int,
        todayKey: String,
        previousDayKey: String,
    ): ActivePeriod? {
        return periods.firstNotNullOfOrNull { period ->
            when {
                period.startMinute < period.endMinute &&
                    minuteOfDay >= period.startMinute && minuteOfDay < period.endMinute ->
                    ActivePeriod(period, "${period.id}:$todayKey")

                period.startMinute > period.endMinute && minuteOfDay >= period.startMinute ->
                    ActivePeriod(period, "${period.id}:$todayKey")

                period.startMinute > period.endMinute && minuteOfDay < period.endMinute ->
                    ActivePeriod(period, "${period.id}:$previousDayKey")

                else -> null
            }
        }
    }

    fun effectiveMode(
        activePeriod: ActivePeriod?,
        overrideKey: String?,
        overrideMode: String?,
    ): String {
        val currentKey = activePeriod?.instanceKey ?: OUTSIDE_KEY
        if (overrideKey == currentKey && overrideMode != null && overrideMode in availableModes) {
            return overrideMode
        }
        return activePeriod?.period?.themeMode ?: SYSTEM_MODE
    }

    fun snapshotMode(mode: String, systemNight: Boolean): String = when (mode) {
        SYSTEM_MODE -> if (systemNight) "2" else "1"
        "1", "2", "3" -> mode
        else -> SYSTEM_MODE
    }
}

object ThemeSchedule {
    private const val PERIODS_KEY = PreferKey.themeSchedule
    private const val OVERRIDE_KEY = "themeScheduleOverrideKey"
    private const val OVERRIDE_MODE_KEY = "themeScheduleOverrideMode"
    private const val APPLIED_KEY = "themeScheduleAppliedOccurrence"
    private const val APPLIED_MODE_KEY = "themeScheduleAppliedMode"
    private val runtimePreferences
        get() = appCtx.getSharedPreferences("theme_schedule_runtime", Context.MODE_PRIVATE)

    fun getPeriods(): List<ThemeSchedulePeriod> {
        val json = appCtx.getPrefString(PERIODS_KEY).orEmpty()
        if (json.isBlank()) return emptyList()
        return runCatching {
            GSON.fromJsonArray<ThemeSchedulePeriod>(json).getOrThrow()
                .takeIf { ThemeScheduleRules.isValid(it) }
                ?: emptyList()
        }.getOrDefault(emptyList())
    }

    fun addOrUpdate(period: ThemeSchedulePeriod): Boolean {
        val periods = getPeriods().toMutableList()
        val index = periods.indexOfFirst { it.id == period.id }
        if (index >= 0) periods[index] = period else periods.add(period)
        return savePeriods(periods)
    }

    fun remove(period: ThemeSchedulePeriod): Boolean =
        savePeriods(getPeriods().filterNot { it.id == period.id })

    private fun savePeriods(periods: List<ThemeSchedulePeriod>): Boolean {
        if (!ThemeScheduleRules.isValid(periods)) return false
        appCtx.putPrefString(PERIODS_KEY, GSON.toJson(periods.sortedBy { it.startMinute }))
        clearManualOverride()
        return true
    }

    fun isEnabled(): Boolean =
        appCtx.getPrefString(PreferKey.themeMode, "0") == ThemeScheduleRules.SCHEDULE_MODE

    fun effectiveThemeMode(): String {
        val configuredMode = appCtx.getPrefString(PreferKey.themeMode, "0") ?: "0"
        if (configuredMode != ThemeScheduleRules.SCHEDULE_MODE) return configuredMode
        val active = activePeriod(Calendar.getInstance())
        return ThemeScheduleRules.effectiveMode(
            active,
            runtimePreferences.getString(OVERRIDE_KEY, null),
            runtimePreferences.getString(OVERRIDE_MODE_KEY, null),
        )
    }

    fun setManualThemeMode(mode: String) {
        if (!isEnabled() || mode !in setOf("1", "2", "3")) return
        val key = activePeriod(Calendar.getInstance())?.instanceKey ?: ThemeScheduleRules.OUTSIDE_KEY
        runtimePreferences.edit()
            .putString(OVERRIDE_KEY, key)
            .putString(OVERRIDE_MODE_KEY, mode)
            .apply()
    }

    fun clearManualOverride() {
        runtimePreferences.edit()
            .remove(OVERRIDE_KEY)
            .remove(OVERRIDE_MODE_KEY)
            .apply()
    }

    fun refresh(context: Context) {
        if (!isEnabled()) return
        val currentKey = activePeriod(Calendar.getInstance())?.instanceKey
            ?: ThemeScheduleRules.OUTSIDE_KEY
        if (runtimePreferences.getString(OVERRIDE_KEY, null) != null &&
            runtimePreferences.getString(OVERRIDE_KEY, null) != currentKey
        ) {
            clearManualOverride()
        }

        val targetSnapshot = snapshotMode(effectiveThemeMode())
        val previousSnapshot = runtimePreferences.getString(APPLIED_MODE_KEY, null)
        val previousOccurrence = runtimePreferences.getString(APPLIED_KEY, null)
        if (targetSnapshot != previousSnapshot) {
            ThemeConfig.applyDayNight(context)
        } else if (currentKey != previousOccurrence) {
            saveAppliedState(currentKey, targetSnapshot)
        }
    }

    fun recordApplied() {
        if (!isEnabled()) return
        val now = Calendar.getInstance()
        val currentKey = activePeriod(now)?.instanceKey ?: ThemeScheduleRules.OUTSIDE_KEY
        val snapshot = snapshotMode(effectiveThemeMode())
        val previousSnapshot = runtimePreferences.getString(APPLIED_MODE_KEY, null)
        if (previousSnapshot != null && previousSnapshot != snapshot) {
            ResourceThemeGeneration.changed()
        }
        saveAppliedState(currentKey, snapshot)
    }

    fun summary(context: Context): String {
        val periods = getPeriods().sortedBy { it.startMinute }
        return if (periods.isEmpty()) {
            context.getString(R.string.theme_schedule_empty)
        } else {
            context.getString(R.string.theme_schedule_count, periods.size)
        }
    }

    private fun activePeriod(now: Calendar): ThemeScheduleRules.ActivePeriod? {
        val previous = (now.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, -1)
        }
        return ThemeScheduleRules.findActivePeriod(
            getPeriods(),
            now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE),
            dayKey(now),
            dayKey(previous),
        )
    }

    private fun dayKey(calendar: Calendar): String =
        "${calendar.timeZone.id}:${calendar.get(Calendar.ERA)}-${calendar.get(Calendar.YEAR)}-${calendar.get(Calendar.DAY_OF_YEAR)}"

    private fun snapshotMode(mode: String): String = ThemeScheduleRules.snapshotMode(
        mode,
        sysConfiguration.isNightMode,
    )

    private fun saveAppliedState(occurrence: String, mode: String) {
        runtimePreferences.edit()
            .putString(APPLIED_KEY, occurrence)
            .putString(APPLIED_MODE_KEY, mode)
            .apply()
    }
}
