package com.baer.hado.dashclock

import android.content.Context
import com.baer.hado.data.local.TodoCacheManager

data class DashClockSettings(
    val selectedListIds: Set<String> = emptySet(),
    val includeNoDueDate: Boolean = true,
    val hideWhenEmpty: Boolean = true,
    val maxItems: Int = DEFAULT_MAX_ITEMS,
    val showListName: Boolean = true,
    /** Show tasks only when due within this many days; [DAYS_BEFORE_ANY] = no limit. Overdue tasks always show. */
    val daysBefore: Int = DAYS_BEFORE_ANY
) {
    companion object {
        const val DAYS_BEFORE_ANY = -1
        val DAYS_BEFORE_OPTIONS = listOf(DAYS_BEFORE_ANY, 0, 1, 2, 3, 5, 7, 14, 30)
        const val DEFAULT_MAX_ITEMS = 5
        val MAX_ITEMS_OPTIONS = listOf(3, 5, 8, 10)
    }
}

object DashClockSettingsManager {
    private const val PREFS_NAME = "hado_dashclock_settings"
    private const val KEY_SELECTED_LIST_IDS = "selected_list_ids"
    private const val KEY_INCLUDE_NO_DUE_DATE = "include_no_due_date"
    private const val KEY_HIDE_WHEN_EMPTY = "hide_when_empty"
    private const val KEY_MAX_ITEMS = "max_items"
    private const val KEY_SHOW_LIST_NAME = "show_list_name"
    private const val KEY_DAYS_BEFORE = "days_before"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): DashClockSettings {
        val p = prefs(context)
        return DashClockSettings(
            selectedListIds = p.getStringSet(KEY_SELECTED_LIST_IDS, emptySet()) ?: emptySet(),
            includeNoDueDate = p.getBoolean(KEY_INCLUDE_NO_DUE_DATE, true),
            hideWhenEmpty = p.getBoolean(KEY_HIDE_WHEN_EMPTY, true),
            maxItems = p.getInt(KEY_MAX_ITEMS, DashClockSettings.DEFAULT_MAX_ITEMS),
            showListName = p.getBoolean(KEY_SHOW_LIST_NAME, true),
            daysBefore = p.getInt(KEY_DAYS_BEFORE, DashClockSettings.DAYS_BEFORE_ANY)
        )
    }

    fun save(context: Context, settings: DashClockSettings) {
        prefs(context).edit().apply {
            putStringSet(KEY_SELECTED_LIST_IDS, settings.selectedListIds)
            putBoolean(KEY_INCLUDE_NO_DUE_DATE, settings.includeNoDueDate)
            putBoolean(KEY_HIDE_WHEN_EMPTY, settings.hideWhenEmpty)
            putInt(KEY_MAX_ITEMS, settings.maxItems)
            putBoolean(KEY_SHOW_LIST_NAME, settings.showListName)
            putInt(KEY_DAYS_BEFORE, settings.daysBefore)
            apply()
        }
        TodoCacheManager.notifyChanged(null)
    }
}
