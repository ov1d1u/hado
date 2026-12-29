package com.baer.hado.dashclock

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.baer.hado.R
import com.baer.hado.data.local.LocalTodoStore
import com.baer.hado.data.local.TodoCacheManager
import com.baer.hado.data.local.TokenManager
import com.baer.hado.ui.theme.HadoTheme
import com.baer.hado.widget.TodoWidgetWorker
import com.baer.hado.widget.WidgetHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DashClockSettingsActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setResult(Activity.RESULT_OK)

        setContent {
            HadoTheme {
                DashClockSettingsScreen(onBack = { finish() })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DashClockSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var settings by remember { mutableStateOf(DashClockSettingsManager.load(context)) }
    var availableLists by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    fun updateSettings(newSettings: DashClockSettings) {
        settings = newSettings
        DashClockSettingsManager.save(context, newSettings)
    }

    LaunchedEffect(Unit) {
        scope.launch {
            val tokenManager = TokenManager(context)
            val lists = withContext(Dispatchers.IO) {
                if (tokenManager.isDemoMode) {
                    val localStore = LocalTodoStore(context)
                    localStore.getLists().map {
                        it.entityId to (it.attributes.friendlyName ?: it.entityId)
                    }
                } else {
                    val result = mutableListOf<Pair<String, String>>()
                    for (accountId in tokenManager.accountIds) {
                        val cached = TodoWidgetWorker.loadCachedWidgetLists(context, accountId)
                        val fetched = if (cached.isNullOrEmpty()) {
                            TodoWidgetWorker.fetchHaLists(context, WidgetHttpClient(context, accountId), strict = false)
                        } else null
                        val accountLists = fetched ?: cached.orEmpty()
                        for (list in accountLists) {
                            result.add(list.entityId to list.name)
                        }
                    }
                    result
                }
            }
            availableLists = lists
            isLoading = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.dashclock_settings_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            // Lists Section
            Text(
                text = stringResource(R.string.dashclock_settings_lists),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(vertical = 8.dp)
            )

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(32.dp))
                }
            } else if (availableLists.isEmpty()) {
                Text(
                    text = stringResource(R.string.widget_no_lists),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        val allSelected = settings.selectedListIds.isEmpty() ||
                                settings.selectedListIds.size == availableLists.size

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    updateSettings(settings.copy(selectedListIds = emptySet()))
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.dashclock_settings_all_lists),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f)
                            )
                            Checkbox(
                                checked = allSelected,
                                onCheckedChange = { checked ->
                                    if (checked) {
                                        updateSettings(settings.copy(selectedListIds = emptySet()))
                                    } else {
                                        updateSettings(settings.copy(selectedListIds = setOf(availableLists.first().first)))
                                    }
                                }
                            )
                        }

                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                        availableLists.forEach { (entityId, name) ->
                            val isChecked = allSelected || entityId in settings.selectedListIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val newIds = if (allSelected) {
                                            availableLists.map { it.first }.toMutableSet().apply { remove(entityId) }
                                        } else {
                                            val current = settings.selectedListIds.toMutableSet()
                                            if (entityId in current) current.remove(entityId) else current.add(entityId)
                                            if (current.size == availableLists.size) emptySet() else current
                                        }
                                        updateSettings(settings.copy(selectedListIds = newIds))
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checked ->
                                        val newIds = if (allSelected) {
                                            if (!checked) {
                                                availableLists.map { it.first }.toMutableSet().apply { remove(entityId) }
                                            } else emptySet()
                                        } else {
                                            val current = settings.selectedListIds.toMutableSet()
                                            if (checked) current.add(entityId) else current.remove(entityId)
                                            if (current.size == availableLists.size) emptySet() else current
                                        }
                                        updateSettings(settings.copy(selectedListIds = newIds))
                                    }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Display Options Section
            Text(
                text = stringResource(R.string.section_layout),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(vertical = 8.dp)
            )

            OutlinedCard(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    // Hide when empty
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                updateSettings(settings.copy(hideWhenEmpty = !settings.hideWhenEmpty))
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.dashclock_settings_hide_empty),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = stringResource(R.string.dashclock_settings_hide_empty_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Switch(
                            checked = settings.hideWhenEmpty,
                            onCheckedChange = { checked ->
                                updateSettings(settings.copy(hideWhenEmpty = checked))
                            }
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    // Include tasks without due dates
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                updateSettings(settings.copy(includeNoDueDate = !settings.includeNoDueDate))
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.dashclock_settings_include_no_due),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = stringResource(R.string.dashclock_settings_include_no_due_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Switch(
                            checked = settings.includeNoDueDate,
                            onCheckedChange = { checked ->
                                updateSettings(settings.copy(includeNoDueDate = checked))
                            }
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    // Show list name
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                updateSettings(settings.copy(showListName = !settings.showListName))
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.dashclock_settings_show_list_name),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = stringResource(R.string.dashclock_settings_show_list_name_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Switch(
                            checked = settings.showListName,
                            onCheckedChange = { checked ->
                                updateSettings(settings.copy(showListName = checked))
                            }
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    // Max items dropdown
                    var expandedDropdown by remember { mutableStateOf(false) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandedDropdown = true },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.dashclock_settings_max_items),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = settings.maxItems.toString(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Box {
                            DropdownMenu(
                                expanded = expandedDropdown,
                                onDismissRequest = { expandedDropdown = false }
                            ) {
                                DashClockSettings.MAX_ITEMS_OPTIONS.forEach { count ->
                                    DropdownMenuItem(
                                        text = { Text(count.toString()) },
                                        onClick = {
                                            updateSettings(settings.copy(maxItems = count))
                                            expandedDropdown = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    // Days before deadline dropdown
                    var expandedDays by remember { mutableStateOf(false) }
                    val daysLabel: @Composable (Int) -> String = { d ->
                        when (d) {
                            DashClockSettings.DAYS_BEFORE_ANY -> stringResource(R.string.dashclock_settings_days_any)
                            0 -> stringResource(R.string.dashclock_settings_days_same_day)
                            else -> pluralStringResource(R.plurals.dashclock_settings_days_before, d, d)
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandedDays = true },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.dashclock_settings_days_before),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = stringResource(R.string.dashclock_settings_days_before_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = daysLabel(settings.daysBefore),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Box {
                            DropdownMenu(
                                expanded = expandedDays,
                                onDismissRequest = { expandedDays = false }
                            ) {
                                DashClockSettings.DAYS_BEFORE_OPTIONS.forEach { days ->
                                    DropdownMenuItem(
                                        text = { Text(daysLabel(days)) },
                                        onClick = {
                                            updateSettings(settings.copy(daysBefore = days))
                                            expandedDays = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}
