package com.ciphertalk.admin.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ciphertalk.admin.AdminApp
import com.ciphertalk.admin.domain.models.AdminAuditEntry
import com.ciphertalk.admin.domain.models.AdminCapabilities
import com.ciphertalk.admin.domain.models.AdminReport
import com.ciphertalk.admin.domain.models.AdminSupportTicket
import com.ciphertalk.admin.domain.models.ROLE_LABEL
import com.ciphertalk.admin.domain.permissions.hasPermission
import com.ciphertalk.admin.domain.models.User
import com.ciphertalk.admin.domain.models.roleWeight
import com.ciphertalk.admin.ui.common.AdminSnackbarHost
import com.ciphertalk.admin.ui.common.formatTime
import com.ciphertalk.admin.ui.common.friendlyError
import com.ciphertalk.admin.ui.common.shortId
import com.ciphertalk.admin.ui.theme.AdminBackground
import com.ciphertalk.admin.ui.theme.AdminDanger
import com.ciphertalk.admin.ui.theme.AdminLine
import com.ciphertalk.admin.ui.theme.AdminSurface
import com.ciphertalk.admin.ui.theme.AdminSurfaceElevated
import kotlinx.coroutines.launch

private val REPORT_REASON = mapOf(
    "spam" to "Спам",
    "abuse" to "Оскорбления",
    "fraud" to "Мошенничество",
    "other" to "Другое"
)

private val REPORT_STATUS = mapOf(
    "open" to "Открыта",
    "reviewing" to "В работе",
    "resolved" to "Решена",
    "dismissed" to "Отклонена"
)

private val TABS = listOf("Жалобы", "Пользователи", "Поддержка", "Аудит")

private val TICKET_STATUS = mapOf(
    "open" to "Открыто",
    "in_progress" to "В работе",
    "closed" to "Закрыто"
)

private val MUTE_OPTIONS = listOf(
    60 to "1 час",
    1440 to "24 часа",
    10080 to "7 дней",
    -1 to "Навсегда",
    0 to "Снять"
)

private data class ReportAction(val report: AdminReport, val status: String)

/**
 * Панель администратора: три вкладки, никаких настроек и kill switch.
 *
 * Все действия проходят через серверные RPC, а видимость кнопок задаёт
 * матрица `admin_capabilities`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    app: AdminApp,
    capabilities: AdminCapabilities,
    onSignOut: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var reports by remember { mutableStateOf<List<AdminReport>>(emptyList()) }
    var users by remember { mutableStateOf<List<User>>(emptyList()) }
    var audit by remember { mutableStateOf<List<AdminAuditEntry>>(emptyList()) }
    var tickets by remember { mutableStateOf<List<AdminSupportTicket>>(emptyList()) }
    var ticketFilter by rememberSaveable { mutableStateOf("all") }
    var selectedTicket by remember { mutableStateOf<AdminSupportTicket?>(null) }
    var ticketReply by remember { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }

    var reportAction by remember { mutableStateOf<ReportAction?>(null) }
    var reportComment by remember { mutableStateOf("") }

    var banTarget by remember { mutableStateOf<User?>(null) }
    var banReason by remember { mutableStateOf("") }

    var muteTarget by remember { mutableStateOf<User?>(null) }
    var muteMinutes by remember { mutableIntStateOf(60) }
    var muteReason by remember { mutableStateOf("") }

    var warnTarget by remember { mutableStateOf<User?>(null) }
    var warnReason by remember { mutableStateOf("") }

    fun toast(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    fun load(showSpinner: Boolean = true) {
        if (showSpinner) loading = true
        scope.launch {
            var firstFailure: String? = null

            app.adminRepository.reports()
                .onSuccess { reports = it }
                .onFailure {
                    if (firstFailure == null) {
                        firstFailure = friendlyError(it, "Не удалось загрузить жалобы")
                    }
                }

            if (capabilities.canViewUsers) {
                app.adminRepository.users()
                    .onSuccess { users = it }
                    .onFailure {
                        if (firstFailure == null) {
                            firstFailure = friendlyError(it, "Не удалось загрузить пользователей")
                        }
                    }
            }

            if (hasPermission("can_view_audit")) {
                app.adminRepository.audit()
                    .onSuccess { audit = it }
                    .onFailure {
                        if (firstFailure == null) {
                            firstFailure = friendlyError(it, "Не удалось загрузить аудит")
                        }
                    }
            }

            if (capabilities.weight >= 20) {
                app.adminRepository.supportTickets(
                    if (ticketFilter == "all") null else ticketFilter
                )
                    .onSuccess { tickets = it }
                    .onFailure {
                        if (firstFailure == null) {
                            firstFailure = friendlyError(it, "Не удалось загрузить обращения")
                        }
                    }
            }

            loading = false
            firstFailure?.let { snackbarHostState.showSnackbar(it) }
        }
    }

    fun reloadUsers() {
        if (!capabilities.canViewUsers) return
        scope.launch {
            app.adminRepository.users()
                .onSuccess { users = it }
                .onFailure { snackbarHostState.showSnackbar(friendlyError(it, "Не удалось обновить пользователей")) }
        }
    }

    fun applyTicket(status: String) {
        val ticket = selectedTicket ?: return
        busy = true
        scope.launch {
            app.adminRepository.updateSupportTicket(ticket.id, status = status)
                .onSuccess {
                    tickets = tickets.map {
                        if (it.id == ticket.id) it.copy(status = status) else it
                    }
                    selectedTicket = ticket.copy(status = status)
                    snackbarHostState.showSnackbar(
                        if (status == "closed") "Обращение закрыто" else "Обращение взято в работу"
                    )
                }
                .onFailure {
                    snackbarHostState.showSnackbar(friendlyError(it, "Не удалось изменить статус"))
                }
            busy = false
        }
    }

    fun replyTicket() {
        val ticket = selectedTicket ?: return
        if (ticketReply.isBlank()) {
            toast("Введите текст ответа")
            return
        }
        busy = true
        scope.launch {
            app.adminRepository.updateSupportTicket(
                ticket.id,
                status = ticket.status,
                reply = ticketReply.trim()
            )
                .onSuccess {
                    tickets = tickets.map {
                        if (it.id == ticket.id) {
                            it.copy(status = ticket.status, adminReply = ticketReply.trim())
                        } else it
                    }
                    selectedTicket = ticket.copy(adminReply = ticketReply.trim())
                    ticketReply = ""
                    snackbarHostState.showSnackbar("Ответ отправлен пользователю")
                }
                .onFailure {
                    snackbarHostState.showSnackbar(friendlyError(it, "Не удалось отправить ответ"))
                }
            busy = false
        }
    }

    fun applyReport() {
        val action = reportAction ?: return
        busy = true
        scope.launch {
            val note = reportComment.trim().takeIf { it.isNotEmpty() }
            app.adminRepository.setReportStatus(action.report.id, action.status, note)
                .onSuccess {
                    reports = reports.map {
                        if (it.id == action.report.id) {
                            it.copy(status = action.status, resolution = note)
                        } else {
                            it
                        }
                    }
                    reportAction = null
                    reportComment = ""
                    snackbarHostState.showSnackbar("Жалоба обновлена")
                }
                .onFailure {
                    snackbarHostState.showSnackbar(friendlyError(it, "Не удалось обновить жалобу"))
                }
            busy = false
        }
    }

    fun applyBan() {
        val target = banTarget ?: return
        val banned = !target.isBanned
        busy = true
        scope.launch {
            val reason = banReason.trim().takeIf { it.isNotEmpty() }
                ?: if (banned) "Нарушение правил" else null
            app.adminRepository.setBan(target.id, banned, reason)
                .onSuccess {
                    users = users.map {
                        if (it.id == target.id) it.copy(isBanned = banned) else it
                    }
                    banTarget = null
                    banReason = ""
                    snackbarHostState.showSnackbar(
                        if (banned) "Пользователь забанен" else "Пользователь разбанен"
                    )
                }
                .onFailure {
                    snackbarHostState.showSnackbar(friendlyError(it, "Не удалось изменить бан"))
                }
            busy = false
        }
    }

    fun applyMute() {
        val target = muteTarget ?: return
        if (muteMinutes != 0 && muteReason.isBlank()) {
            toast("Укажите причину мута")
            return
        }
        busy = true
        scope.launch {
            app.adminRepository.setMute(target.id, muteMinutes, muteReason)
                .onSuccess {
                    muteTarget = null
                    muteReason = ""
                    snackbarHostState.showSnackbar(
                        if (muteMinutes == 0) "Мут снят" else "Мут выдан"
                    )
                    reloadUsers()
                }
                .onFailure {
                    snackbarHostState.showSnackbar(friendlyError(it, "Не удалось изменить мут"))
                }
            busy = false
        }
    }

    fun applyWarn() {
        val target = warnTarget ?: return
        if (warnReason.isBlank()) {
            toast("Укажите причину предупреждения")
            return
        }
        busy = true
        scope.launch {
            app.adminRepository.warn(target.id, warnReason)
                .onSuccess {
                    warnTarget = null
                    warnReason = ""
                    snackbarHostState.showSnackbar("Предупреждение выдано")
                }
                .onFailure {
                    snackbarHostState.showSnackbar(friendlyError(it, "Не удалось выдать предупреждение"))
                }
            busy = false
        }
    }

    LaunchedEffect(Unit) { load() }

    val currentUserId = app.authRepository.currentUserId
    val canAct: (User) -> Boolean = { user ->
        user.id != currentUserId &&
            capabilities.canActOn(user.role, roleWeight(user.role))
    }

    val filteredUsers = users.filter { user ->
        search.isBlank() ||
            user.username?.contains(search, ignoreCase = true) == true ||
            user.displayName?.contains(search, ignoreCase = true) == true
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AdminBackground)
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { AdminSnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                "Администрирование",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        capabilities.badge,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Text(
                                    ROLE_LABEL[capabilities.role] ?: capabilities.role,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = { load() }, enabled = !loading) {
                            Icon(Icons.Default.Refresh, contentDescription = "Обновить")
                        }
                        IconButton(onClick = onSignOut) {
                            Icon(
                                Icons.AutoMirrored.Filled.ExitToApp,
                                contentDescription = "Выйти"
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                        actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                if (capabilities.readOnly) {
                    Surface(
                        color = AdminSurfaceElevated,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, AdminLine),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Text(
                            "Роль «Помощник»: доступ только для чтения.",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                TabRow(
                    selectedTabIndex = tab,
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.primary,
                    divider = { HorizontalDivider(color = AdminLine) }
                ) {
                    TABS.forEachIndexed { index, label ->
                        Tab(
                            selected = tab == index,
                            onClick = { tab = index },
                            text = {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.titleSmall
                                )
                            }
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    when {
                        loading -> Box(
                            Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }

                        tab == 0 -> ReportsTab(
                            capabilities = capabilities,
                            reports = reports,
                            onAction = { report, status ->
                                reportAction = ReportAction(report, status)
                                reportComment = ""
                            }
                        )

                        tab == 1 -> UsersTab(
                            capabilities = capabilities,
                            users = filteredUsers,
                            search = search,
                            onSearch = { search = it },
                            canAct = canAct,
                            busy = busy,
                            onBan = { user ->
                                banTarget = user
                                banReason = ""
                            },
                            onMute = { user ->
                                muteTarget = user
                                muteMinutes = 60
                                muteReason = ""
                            },
                            onWarn = { user ->
                                warnTarget = user
                                warnReason = ""
                            }
                        )

                        tab == 2 -> SupportTab(
                            capabilities = capabilities,
                            tickets = tickets,
                            filter = ticketFilter,
                            onFilter = {
                                ticketFilter = it
                                load(showSpinner = false)
                            },
                            onReload = { load(showSpinner = false) },
                            onOpen = { ticket ->
                                selectedTicket = ticket
                                ticketReply = ticket.adminReply.orEmpty()
                            },
                            busy = busy
                        )

                        else -> AuditTab(
                            capabilities = capabilities,
                            entries = audit
                        )
                    }
                }
            }
        }

        reportAction?.let { action ->
            val title = when (action.status) {
                "reviewing" -> "Взять в работу"
                "resolved" -> "Решить жалобу"
                else -> "Отклонить жалобу"
            }
            AlertDialog(
                onDismissRequest = { if (!busy) reportAction = null },
                title = { Text(title) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Жалоба ${shortId(action.report.id)} · " +
                                (REPORT_REASON[action.report.reason] ?: action.report.reason),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = reportComment,
                            onValueChange = { reportComment = it.take(2000) },
                            label = { Text("Комментарий (необязательно)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { applyReport() }, enabled = !busy) {
                        Text("Подтвердить")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { reportAction = null }, enabled = !busy) {
                        Text("Отмена")
                    }
                }
            )
        }

        banTarget?.let { target ->
            val willBan = !target.isBanned
            AlertDialog(
                onDismissRequest = { if (!busy) banTarget = null },
                title = { Text(if (willBan) "Забанить пользователя" else "Разбанить пользователя") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "${target.label} (@${target.username ?: "—"})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            if (willBan) {
                                "Пользователь потеряет доступ к приложению."
                            } else {
                                "Пользователь снова сможет пользоваться приложением."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (willBan) {
                            OutlinedTextField(
                                value = banReason,
                                onValueChange = { banReason = it.take(300) },
                                label = { Text("Причина (необязательно)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { applyBan() }, enabled = !busy) {
                        Text(if (willBan) "Забанить" else "Разбанить")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { banTarget = null }, enabled = !busy) {
                        Text("Отмена")
                    }
                }
            )
        }

        muteTarget?.let { target ->
            AlertDialog(
                onDismissRequest = { if (!busy) muteTarget = null },
                title = { Text("Мут ${target.label}") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Длительность",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                MUTE_OPTIONS.take(3).forEach { (minutes, label) ->
                                    MuteChip(
                                        label = label,
                                        selected = muteMinutes == minutes,
                                        onClick = { muteMinutes = minutes }
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                MUTE_OPTIONS.drop(3).forEach { (minutes, label) ->
                                    MuteChip(
                                        label = label,
                                        selected = muteMinutes == minutes,
                                        onClick = { muteMinutes = minutes }
                                    )
                                }
                            }
                        }
                        if (muteMinutes != 0) {
                            OutlinedTextField(
                                value = muteReason,
                                onValueChange = { muteReason = it.take(300) },
                                label = { Text("Причина") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (muteMinutes < 0 && capabilities.weight < 60) {
                                Text(
                                    "Бессрочный мут доступен с роли админа.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { applyMute() }, enabled = !busy) {
                        Text("Применить")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { muteTarget = null }, enabled = !busy) {
                        Text("Отмена")
                    }
                }
            )
        }

        warnTarget?.let { target ->
            AlertDialog(
                onDismissRequest = { if (!busy) warnTarget = null },
                title = { Text("Предупреждение ${target.label}") },
                text = {
                    OutlinedTextField(
                        value = warnReason,
                        onValueChange = { warnReason = it.take(300) },
                        label = { Text("Причина") },
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    TextButton(onClick = { applyWarn() }, enabled = !busy) {
                        Text("Выдать")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { warnTarget = null }, enabled = !busy) {
                        Text("Отмена")
                    }
                }
            )
        }

        selectedTicket?.let { ticket ->
            AlertDialog(
                onDismissRequest = { if (!busy) selectedTicket = null },
                title = { Text("Обращение #${shortId(ticket.id)}") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "${ticket.displayName.ifBlank { if (ticket.username.isNotBlank()) "@${ticket.username}" else "Пользователь" }} · " +
                                (ticket.createdAt.orEmpty()),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(ticket.subject, fontWeight = FontWeight.SemiBold)
                        Text(
                            ticket.message,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 8,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "Статус: ${TICKET_STATUS[ticket.status] ?: ticket.status}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (!ticket.adminReply.isNullOrBlank()) {
                            Text(
                                "Ответ: ${ticket.adminReply}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedTextField(
                            value = ticketReply,
                            onValueChange = { ticketReply = it.take(8000) },
                            label = { Text("Ответ пользователю") },
                            minLines = 3,
                            maxLines = 6,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { replyTicket() }, enabled = !busy && ticketReply.isNotBlank()) {
                        Text("Ответить")
                    }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = { applyTicket("in_progress") },
                            enabled = !busy && ticket.status != "in_progress"
                        ) { Text("В работу") }
                        TextButton(
                            onClick = { applyTicket("closed") },
                            enabled = !busy && ticket.status != "closed"
                        ) { Text("Закрыть") }
                        TextButton(onClick = { selectedTicket = null }, enabled = !busy) { Text("Отмена") }
                    }
                }
            )
        }
    }
}

@Composable
private fun MuteChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
        shape = RoundedCornerShape(10.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
        )
    )
}

@Composable
private fun ReportsTab(
    capabilities: AdminCapabilities,
    reports: List<AdminReport>,
    onAction: (AdminReport, String) -> Unit
) {
    if (reports.isEmpty()) {
        EmptyState("Жалоб пока нет.")
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(reports, key = { it.id }) { report ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = AdminSurface,
                border = BorderStroke(1.dp, AdminLine),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            REPORT_REASON[report.reason] ?: report.reason,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.weight(1f))
                        StatusChip(
                            text = REPORT_STATUS[report.status] ?: report.status,
                            color = when (report.status) {
                                "resolved" -> MaterialTheme.colorScheme.primary
                                "dismissed" -> MaterialTheme.colorScheme.onSurfaceVariant
                                "reviewing" -> MaterialTheme.colorScheme.tertiary
                                else -> AdminDanger
                            }
                        )
                    }

                    Text(
                        "Автор: ${shortId(report.reporterId)} → цель: ${shortId(report.reportedId)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    report.details?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    report.resolution?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            "Решение: $it",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Text(
                        formatTime(report.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (capabilities.canManageReports && report.status in setOf("open", "reviewing")) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (report.status == "open") {
                                TextButton(onClick = { onAction(report, "reviewing") }) {
                                    Text("В работу")
                                }
                            }
                            TextButton(onClick = { onAction(report, "resolved") }) {
                                Text("Решить")
                            }
                            TextButton(onClick = { onAction(report, "dismissed") }) {
                                Text("Отклонить", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UsersTab(
    capabilities: AdminCapabilities,
    users: List<User>,
    search: String,
    onSearch: (String) -> Unit,
    canAct: (User) -> Boolean,
    busy: Boolean,
    onBan: (User) -> Unit,
    onMute: (User) -> Unit,
    onWarn: (User) -> Unit
) {
    if (!capabilities.canViewUsers) {
        EmptyState("Нет доступа к списку пользователей.")
        return
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = search,
            onValueChange = onSearch,
            label = { Text("Поиск по имени или @username") },
            leadingIcon = {
                Icon(Icons.Default.Search, contentDescription = null)
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        )

        if (users.isEmpty()) {
            EmptyState("Пользователи не найдены.")
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(users, key = { it.id }) { user ->
                val act = canAct(user)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = AdminSurface,
                    border = BorderStroke(1.dp, AdminLine),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .background(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    user.initial,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Spacer(Modifier.width(10.dp))

                            Column(Modifier.weight(1f)) {
                                Text(
                                    user.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "@${user.username ?: "—"} · ${user.tier}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Spacer(Modifier.width(8.dp))

                            Text(
                                ROLE_LABEL[user.role] ?: user.role,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (user.isBanned) {
                                StatusChip(
                                    text = "забанен",
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            if (!user.mutedUntil.isNullOrBlank()) {
                                StatusChip(
                                    text = "мут до ${formatTime(user.mutedUntil)}",
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }
                        }

                        if (act && (hasPermission("can_ban") || hasPermission("can_mute"))) {
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                if (hasPermission("can_ban")) {
                                    TextButton(
                                        onClick = { onBan(user) },
                                        enabled = !busy,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            if (user.isBanned) "Разбанить" else "Забанить",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (user.isBanned) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.error
                                            }
                                        )
                                    }
                                }
                                if (hasPermission("can_mute")) {
                                    TextButton(
                                        onClick = { onMute(user) },
                                        enabled = !busy,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text("Мут", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                if (hasPermission("can_mute")) {
                                    TextButton(
                                        onClick = { onWarn(user) },
                                        enabled = !busy,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text("Предупредить", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SupportTab(
    capabilities: AdminCapabilities,
    tickets: List<AdminSupportTicket>,
    filter: String,
    onFilter: (String) -> Unit,
    onReload: () -> Unit,
    onOpen: (AdminSupportTicket) -> Unit,
    busy: Boolean
) {
    if (capabilities.weight < 20) {
        EmptyState("Поддержка доступна сотрудникам с весом роли от 20.")
        return
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = filter == "all",
                    onClick = { onFilter("all") },
                    label = { Text("Все") }
                )
                FilterChip(
                    selected = filter == "open",
                    onClick = { onFilter("open") },
                    label = { Text("Открытые") }
                )
                FilterChip(
                    selected = filter == "in_progress",
                    onClick = { onFilter("in_progress") },
                    label = { Text("В работе") }
                )
                FilterChip(
                    selected = filter == "closed",
                    onClick = { onFilter("closed") },
                    label = { Text("Закрытые") }
                )
            }
            IconButton(onClick = onReload, enabled = !busy) {
                Icon(Icons.Default.Refresh, contentDescription = "Обновить")
            }
        }

        if (tickets.isEmpty()) {
            EmptyState("Обращений с таким статусом нет.")
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(tickets, key = { it.id }) { ticket ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AdminSurface,
                    border = BorderStroke(1.dp, AdminLine),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpen(ticket) }
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            "#${shortId(ticket.id)} · ${ticket.subject}",
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            ticket.displayName.ifBlank {
                                if (ticket.username.isNotBlank()) "@${ticket.username}" else "Пользователь"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            ticket.message,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(6.dp))
                        StatusChip(
                            TICKET_STATUS[ticket.status] ?: ticket.status,
                            when (ticket.status) {
                                "open" -> AdminSurfaceElevated
                                "in_progress" -> MaterialTheme.colorScheme.primary
                                else -> AdminLine
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AuditTab(
    capabilities: AdminCapabilities,
    entries: List<AdminAuditEntry>
) {
    if (!hasPermission("can_view_audit")) {
        EmptyState("Нет доступа к журналу аудита.")
        return
    }

    if (entries.isEmpty()) {
        EmptyState("Записей пока нет.")
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(entries, key = { it.id }) { entry ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = AdminSurface,
                border = BorderStroke(1.dp, AdminLine),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        entry.actionLabel ?: entry.actionType,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "${formatTime(entry.createdAt)} · @${entry.adminUsername ?: "система"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    val target = entry.targetUsername?.takeIf { it.isNotBlank() }?.let { "@$it" }
                        ?: entry.targetId
                    if (!target.isNullOrBlank()) {
                        Text(
                            "Цель: $target",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    entry.details?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusChip(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.14f)
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}

@Composable
private fun EmptyState(text: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
