package com.soupresso.cashregister.ui.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.soupresso.cashregister.data.api.ApiClient
import com.soupresso.cashregister.data.model.*
import com.soupresso.cashregister.ui.components.*
import com.soupresso.cashregister.ui.theme.*
import com.soupresso.cashregister.util.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

// ── ViewModel ─────────────────────────────────────────────────────────────────

data class TasksUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val tasks: List<Task> = emptyList(),
    val filter: String = "pending",  // "pending" | "all" | "done" | "cancelled"
    val actionOk: String? = null,
    val actionError: String? = null,
)

class TasksViewModel : ViewModel() {
    private val _state = MutableStateFlow(TasksUiState())
    val state = _state.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val resp = ApiClient.tasks().getTasks()
                _state.update { it.copy(loading = false, tasks = resp.body()?.tasks ?: emptyList()) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message) }
            }
        }
    }

    fun setFilter(f: String) = _state.update { it.copy(filter = f) }

    fun updateStatus(id: Int, status: String) {
        viewModelScope.launch {
            try {
                val resp = ApiClient.tasks().updateTaskStatus(id, mapOf("status" to status))
                if (resp.isSuccessful) { _state.update { it.copy(actionOk = "Status updated") }; load() }
                else _state.update { it.copy(actionError = "Update failed") }
            } catch (e: Exception) { _state.update { it.copy(actionError = e.message) } }
        }
    }

    fun createTask(title: String, description: String, assignees: List<String>, dueDate: String?, status: String) {
        viewModelScope.launch {
            try {
                val resp = ApiClient.tasks().createTask(SaveTaskRequest(title, description.ifBlank { null }, assignees, dueDate?.ifBlank { null }, status))
                if (resp.isSuccessful) { _state.update { it.copy(actionOk = "Task created") }; load() }
                else _state.update { it.copy(actionError = "Create failed") }
            } catch (e: Exception) { _state.update { it.copy(actionError = e.message) } }
        }
    }

    fun updateTask(id: Int, title: String, description: String, assignees: List<String>, dueDate: String?, status: String) {
        viewModelScope.launch {
            try {
                val resp = ApiClient.tasks().updateTask(id, SaveTaskRequest(title, description.ifBlank { null }, assignees, dueDate?.ifBlank { null }, status))
                if (resp.isSuccessful) { _state.update { it.copy(actionOk = "Task updated") }; load() }
                else _state.update { it.copy(actionError = "Update failed") }
            } catch (e: Exception) { _state.update { it.copy(actionError = e.message) } }
        }
    }

    fun clearResult() = _state.update { it.copy(actionOk = null, actionError = null) }
}

// ── Screen ────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(
    onOpenDrawer: () -> Unit,
    vm: TasksViewModel = viewModel(),
) {
    val state by vm.state.collectAsState()
    var showCreateForm by remember { mutableStateOf(false) }
    var editingTask by remember { mutableStateOf<Task?>(null) }

    LaunchedEffect(state.actionOk) {
        if (state.actionOk != null) { kotlinx.coroutines.delay(2000); vm.clearResult() }
    }

    Scaffold(
        topBar = {
            SoupressoTopBar(
                title = "Tasks",
                onMenuClick = onOpenDrawer,
                actions = {
                    IconButton(onClick = { vm.load() }) { Icon(Icons.Default.Refresh, contentDescription = "Refresh") }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreateForm = true }, containerColor = BrandGreen) {
                Icon(Icons.Default.Add, contentDescription = "New Task", tint = Color.White)
            }
        },
        snackbarHost = {
            if (state.actionOk != null) {
                Snackbar(modifier = Modifier.padding(8.dp), containerColor = BrandGreen) {
                    Text(state.actionOk!!, color = Color.White)
                }
            }
            if (state.actionError != null) {
                Snackbar(modifier = Modifier.padding(8.dp), containerColor = RedNegative) {
                    Text(state.actionError!!, color = Color.White)
                }
            }
        }
    ) { pad ->
        val appCovering = LocalAppLoadingCovered.current
        if (state.loading && state.tasks.isEmpty() && !appCovering) {
            SoupressoLoadingScreen("Pulling your to-do list…")
            return@Scaffold
        }
        if (state.error != null) {
            Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(state.error!!, color = RedNegative)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { vm.load() }) { Text("Retry") }
                }
            }
            return@Scaffold
        }

        Column(Modifier.fillMaxSize().padding(pad).background(MaterialTheme.colorScheme.background)) {
            // Filter tabs
            ScrollableTabRow(
                selectedTabIndex = listOf("pending", "all", "done", "cancelled").indexOf(state.filter).coerceAtLeast(0),
                containerColor = MaterialTheme.colorScheme.background,
                contentColor = BrandGreen,
                edgePadding = 8.dp,
            ) {
                listOf("pending" to "Pending", "all" to "All", "done" to "Done", "cancelled" to "Cancelled").forEach { (key, label) ->
                    Tab(
                        selected = state.filter == key,
                        onClick = { vm.setFilter(key) },
                        text = { Text(label, style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }
            HorizontalDivider()

            val filtered = when (state.filter) {
                "pending" -> state.tasks.filter { it.status == "open" || it.status == "in_progress" }
                "done" -> state.tasks.filter { it.status == "done" }
                "cancelled" -> state.tasks.filter { it.status == "cancelled" }
                else -> state.tasks
            }

            if (filtered.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState("✅", "No tasks", "Create a task with the + button")
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filtered) { task ->
                        TaskCard(
                            task = task,
                            onToggleDone = {
                                val newStatus = if (task.status == "done") "open" else "done"
                                vm.updateStatus(task.id, newStatus)
                            },
                            onEdit = { editingTask = task },
                        )
                    }
                    item { Spacer(Modifier.height(72.dp)) }
                }
            }
        }

        if (showCreateForm) {
            TaskFormSheet(
                task = null,
                onSave = { title, desc, assignees, dueDate, status -> vm.createTask(title, desc, assignees, dueDate, status); showCreateForm = false },
                onDismiss = { showCreateForm = false },
            )
        }
        editingTask?.let { task ->
            TaskFormSheet(
                task = task,
                onSave = { title, desc, assignees, dueDate, status -> vm.updateTask(task.id, title, desc, assignees, dueDate, status); editingTask = null },
                onDismiss = { editingTask = null },
            )
        }
    }
}

// ── Task Card ─────────────────────────────────────────────────────────────────

@Composable
private fun TaskCard(task: Task, onToggleDone: () -> Unit, onEdit: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val isDone = task.status == "done"
    val isCancelled = task.status == "cancelled"

    SoupressoCard {
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = isDone,
                onCheckedChange = { onToggleDone() },
                colors = CheckboxDefaults.colors(checkedColor = BrandGreen),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    task.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (isCancelled) appColors.textTertiary else appColors.textPrimary,
                )
                if (task.dueDate != null || task.assignees.isNotEmpty()) {
                    Text(
                        listOfNotNull(
                            task.dueDate?.let { "Due $it" },
                            if (task.assignees.isNotEmpty()) task.assignees.joinToString(", ") else null,
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = appColors.textSecondary,
                    )
                }
            }
            StatusChip(task.status)
            IconButton(onClick = onEdit, Modifier.size(32.dp)) {
                Icon(Icons.Default.Edit, contentDescription = "Edit", tint = appColors.textTertiary, modifier = Modifier.size(16.dp))
            }
        }
        if (expanded && task.description != null) {
            Spacer(Modifier.height(4.dp))
            Text(task.description, style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary, modifier = Modifier.padding(horizontal = 4.dp))
        }
        if (expanded && task.comments.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            task.comments.takeLast(3).forEach { comment ->
                Text("• ${comment.comment}", style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary, modifier = Modifier.padding(start = 4.dp, bottom = 2.dp))
            }
        }
    }
}

@Composable
private fun StatusChip(status: String) {
    val (bg, label) = when (status) {
        "done" -> BrandGreen.copy(alpha = 0.1f) to "Done"
        "in_progress" -> BrandGold.copy(alpha = 0.15f) to "In Progress"
        "cancelled" -> appColors.textTertiary.copy(alpha = 0.1f) to "Cancelled"
        else -> appColors.textSecondary.copy(alpha = 0.1f) to "Open"
    }
    Surface(shape = MaterialTheme.shapes.small, color = bg, modifier = Modifier.padding(horizontal = 4.dp)) {
        Text(label, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall)
    }
}

// ── Task Form Sheet ───────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskFormSheet(
    task: Task?,
    onSave: (String, String, List<String>, String?, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf(task?.title ?: "") }
    var description by remember { mutableStateOf(task?.description ?: "") }
    var dueDate by remember { mutableStateOf(task?.dueDate ?: "") }
    var status by remember { mutableStateOf(task?.status ?: "open") }
    val selectedAssignees = remember { mutableStateListOf<String>().also { it.addAll(task?.assignees ?: emptyList()) } }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(16.dp).navigationBarsPadding().verticalScroll(rememberScrollState())) {
            Text(if (task == null) "New Task" else "Edit Task", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = title, onValueChange = { title = it },
                label = { Text("Title *") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = description, onValueChange = { description = it },
                label = { Text("Description") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = dueDate, onValueChange = { dueDate = it },
                label = { Text("Due Date (YYYY-MM-DD)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen),
            )
            Spacer(Modifier.height(8.dp))

            // Status
            Text("Status", style = MaterialTheme.typography.labelMedium, color = appColors.textSecondary)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("open" to "Open", "in_progress" to "In Progress", "done" to "Done", "cancelled" to "Cancelled").forEach { (k, l) ->
                    FilterChip(
                        selected = status == k,
                        onClick = { status = k },
                        label = { Text(l, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = BrandGreen, selectedLabelColor = Color.White),
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Text("Assignees", style = MaterialTheme.typography.labelMedium, color = appColors.textSecondary)
            Spacer(Modifier.height(4.dp))
            // Show STAFF_NAMES for picking assignees
            STAFF_NAMES.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { name ->
                        FilterChip(
                            selected = name in selectedAssignees,
                            onClick = { if (name in selectedAssignees) selectedAssignees.remove(name) else selectedAssignees.add(name) },
                            label = { Text(name.split(" ").first(), style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = BrandGreen, selectedLabelColor = Color.White),
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            }

            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { onSave(title, description, selectedAssignees.toList(), dueDate.ifBlank { null }, status) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = androidx.compose.ui.graphics.Color.White),
                enabled = title.isNotBlank(),
            ) { Text(if (task == null) "Create Task" else "Save Changes") }
        }
    }
}

// STAFF_NAMES reused from EntryViewModel scope (kept in sync)
private val STAFF_NAMES = listOf(
    "Ashraful", "Shagor", "Shaibal", "Sadman", "Arman (Josh)", "Arman Mahmud",
    "Himel", "Hridoy", "Zamil", "Ezaz", "Shakil", "Limon", "Nazmul Rabbi",
    "Supto", "Chef (Sujit)",
)
