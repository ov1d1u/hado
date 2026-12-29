package com.baer.hado.dashclock

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.baer.hado.R
import com.baer.hado.data.local.LocalTodoStore
import com.baer.hado.data.local.TodoCacheManager
import com.baer.hado.data.local.TokenManager
import com.baer.hado.data.model.TodoItem
import com.baer.hado.ui.MainActivity
import com.baer.hado.widget.TodoWidgetWorker
import com.baer.hado.widget.WidgetHttpClient
import com.baer.hado.widget.WidgetListData
import com.google.android.apps.dashclock.api.DashClockExtension
import com.google.android.apps.dashclock.api.ExtensionData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

class HadoDashClockExtension : DashClockExtension() {

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var cacheObserverJob: Job? = null

    override fun onInitialize(isReconnect: Boolean) {
        super.onInitialize(isReconnect)
        setUpdateWhenScreenOn(true)

        // Observe local cache changes so the extension updates immediately when tasks change
        cacheObserverJob?.cancel()
        cacheObserverJob = serviceScope.launch {
            // Cache writes arrive in bursts (one per list/item); coalesce them into one refresh
            @OptIn(FlowPreview::class)
            TodoCacheManager.updates.debounce(UPDATE_DEBOUNCE_MS).collect {
                onUpdateData(UPDATE_REASON_CONTENT_CHANGED)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        cacheObserverJob?.cancel()
        serviceScope.cancel()
    }

    override fun onUpdateData(reason: Int) {
        val tokenManager = TokenManager(this)
        if (!tokenManager.isLoggedIn) {
            publishUpdate(ExtensionData().visible(false))
            return
        }

        val settings = DashClockSettingsManager.load(this)
        val lists = loadLists(tokenManager, reason)

        val uncompletedTasks = mutableListOf<DisplayTask>()
        for (list in lists) {
            if (settings.selectedListIds.isNotEmpty() && list.entityId !in settings.selectedListIds) {
                continue
            }
            for (item in list.items) {
                if (item.isCompleted) continue
                if (!settings.includeNoDueDate && item.due.isNullOrBlank()) continue
                if (settings.daysBefore >= 0) {
                    val dueDate = item.dueDateTime?.toLocalDate() ?: item.dueDate
                    if (dueDate != null &&
                        ChronoUnit.DAYS.between(LocalDate.now(), dueDate) > settings.daysBefore
                    ) continue
                }
                uncompletedTasks.add(
                    DisplayTask(
                        item = item,
                        listName = list.name,
                        listEntityId = list.entityId
                    )
                )
            }
        }

        uncompletedTasks.sortWith { a, b ->
            val timeA = getEffectiveSortTime(a.item)
            val timeB = getEffectiveSortTime(b.item)
            when {
                timeA != null && timeB != null -> {
                    val cmp = timeA.compareTo(timeB)
                    if (cmp != 0) cmp else a.item.summary.compareTo(b.item.summary, ignoreCase = true)
                }
                timeA != null -> -1
                timeB != null -> 1
                else -> a.item.summary.compareTo(b.item.summary, ignoreCase = true)
            }
        }

        val totalCount = uncompletedTasks.size
        if (totalCount == 0) {
            if (settings.hideWhenEmpty) {
                publishUpdate(ExtensionData().visible(false))
            } else {
                publishUpdate(
                    ExtensionData()
                        .visible(true)
                        .icon(R.drawable.ic_dashclock_tasks)
                        .status("0")
                        .expandedTitle(getString(R.string.dashclock_all_done))
                        .expandedBody(null)
                        .clickIntent(createClickIntent(settings))
                )
            }
            return
        }

        val distinctLists = uncompletedTasks.map { it.listEntityId }.distinct()
        val showListBadge = settings.showListName && distinctLists.size > 1

        val displayed = uncompletedTasks.take(settings.maxItems)
        val bodyLines = displayed.map { task ->
            val dueStr = formatDue(this, task.item)
            buildString {
                append("• ")
                append(task.item.summary)
                if (showListBadge) {
                    append(" (${task.listName})")
                }
                if (dueStr != null) {
                    append(" · ")
                    append(dueStr)
                }
            }
        }

        val extra = totalCount - displayed.size
        val allBodyLines = if (extra > 0) {
            bodyLines + getString(R.string.dashclock_more_tasks, extra)
        } else {
            bodyLines
        }
        val bodyText = allBodyLines.joinToString("\n").take(900)

        val statusText = totalCount.toString()
        val titleText = resources.getQuantityString(
            R.plurals.dashclock_upcoming_tasks_title,
            totalCount,
            totalCount
        )

        val data = ExtensionData()
            .visible(true)
            .icon(R.drawable.ic_dashclock_tasks)
            .status(statusText)
            .expandedTitle(titleText)
            .expandedBody(bodyText)
            .contentDescription("$titleText. $bodyText")
            .clickIntent(createClickIntent(settings))

        publishUpdate(data)
    }

    private fun loadLists(tokenManager: TokenManager, reason: Int): List<WidgetListData> {
        if (tokenManager.isDemoMode) {
            val localStore = LocalTodoStore(this)
            return localStore.getLists().map { list ->
                WidgetListData(
                    entityId = list.entityId,
                    name = list.attributes.friendlyName ?: list.entityId,
                    items = localStore.getItems(list.entityId)
                )
            }
        }

        val allLists = mutableListOf<WidgetListData>()
        val shouldFetchRemote = reason == UPDATE_REASON_MANUAL ||
                reason == UPDATE_REASON_PERIODIC ||
                reason == UPDATE_REASON_INITIAL

        for (accountId in tokenManager.accountIds) {
            val cached = TodoWidgetWorker.loadCachedWidgetLists(this, accountId)
            val lists = if (shouldFetchRemote || cached.isNullOrEmpty()) {
                TodoWidgetWorker.fetchHaLists(this, WidgetHttpClient(this, accountId), strict = false)
                    ?: cached.orEmpty()
            } else {
                cached
            }
            allLists.addAll(lists)
        }
        return allLists
    }

    private fun createClickIntent(settings: DashClockSettings): Intent {
        return if (settings.selectedListIds.size == 1) {
            val listId = settings.selectedListIds.first()
            Intent(Intent.ACTION_VIEW, Uri.parse("hado://list/$listId")).apply {
                setPackage(packageName)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        } else {
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        }
    }

    private fun getEffectiveSortTime(item: TodoItem): LocalDateTime? {
        val dt = item.dueDateTime
        if (dt != null) return dt
        val d = item.dueDate
        if (d != null) return d.atTime(23, 59, 59)
        return null
    }

    private fun formatDue(context: Context, item: TodoItem): String? {
        val now = LocalDate.now()
        val dt = item.dueDateTime
        if (dt != null) {
            val dueDate = dt.toLocalDate()
            val daysDiff = ChronoUnit.DAYS.between(now, dueDate)
            val timeStr = dt.format(
                DateTimeFormatter.ofPattern(
                    if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
                )
            )
            val relative = when {
                daysDiff < -1L -> context.getString(R.string.due_days_ago, -daysDiff)
                daysDiff == -1L -> context.getString(R.string.due_yesterday)
                daysDiff == 0L -> context.getString(R.string.due_today_time, timeStr)
                daysDiff == 1L -> context.getString(R.string.due_tomorrow_time, timeStr)
                daysDiff in 2L..7L -> context.getString(R.string.due_in_days, daysDiff)
                else -> dt.format(DateTimeFormatter.ofPattern("MMM d"))
            }
            return if (item.isOverdue) "⚠ $relative" else relative
        }

        val d = item.dueDate
        if (d != null) {
            val daysDiff = ChronoUnit.DAYS.between(now, d)
            val relative = when {
                daysDiff < -1L -> context.getString(R.string.due_days_ago, -daysDiff)
                daysDiff == -1L -> context.getString(R.string.due_yesterday)
                daysDiff == 0L -> context.getString(R.string.due_today)
                daysDiff == 1L -> context.getString(R.string.due_tomorrow)
                daysDiff in 2L..7L -> context.getString(R.string.due_in_days, daysDiff)
                else -> d.format(DateTimeFormatter.ofPattern("MMM d"))
            }
            return if (item.isOverdue) "⚠ $relative" else relative
        }

        return null
    }

    private companion object {
        const val UPDATE_DEBOUNCE_MS = 500L
    }

    private data class DisplayTask(
        val item: TodoItem,
        val listName: String,
        val listEntityId: String
    )
}
