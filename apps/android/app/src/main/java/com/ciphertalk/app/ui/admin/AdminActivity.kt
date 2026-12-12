package com.ciphertalk.app.ui.admin

import com.ciphertalk.app.ui.common.LocalizedActivity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ciphertalk.app.CipherTalkApp
import com.ciphertalk.app.domain.models.AdminAuditEntry
import com.ciphertalk.app.domain.models.AdminCapabilities
import com.ciphertalk.app.domain.models.AdminReport
import com.ciphertalk.app.domain.models.ROLE_LABEL
import com.ciphertalk.app.domain.models.User
import com.ciphertalk.app.domain.models.roleWeight
import com.ciphertalk.app.ui.common.friendlyError
import com.ciphertalk.app.ui.security.PinLockGate
import com.ciphertalk.app.ui.theme.CipherLine
import com.ciphertalk.app.ui.theme.CipherTalkTheme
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

private enum class AdminTab(val label: String) {
    REPORTS("Жалобы"),
    USERS("Пользователи"),
    AUDIT("Аудит")
}

/**
 * Мобильная панель администратора.
 *
 * Набор вкладок и кнопок задаёт `admin_capabilities`: помощник видит всё
 * только для чтения, модератор разбирает жалобы, админ и выше банит и
 * мутит. Системные настройки и kill switch сюда не выведены намеренно —
 * они остаются в десктопной панели.
 */
class AdminActivity : LocalizedActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CipherTalkTheme {
                PinLockGate {
                    AdminScreen(onBack = { finish() })
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdminScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as CipherTalkApp
    val scope = rememberCoroutineScope()

    var caps by remember { mutableStateOf<AdminCapabilities?>(null) }
    var reports by remember { mutableStateOf<List<AdminReport>>(emptyList()) }
    var users by remember { mutableStateOf<List<User>>(emptyList()) }
    var audit by remember { mutableStateOf<List<AdminAuditEntry>>(emptyList()) }
    var tab by remember { mutableStateOf(AdminTab.REPORTS) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }

    var muteTarget by remember { mutableStateOf<User?>(null) }
    var muteMinutes by remember { mutableStateOf(60) }
    var muteReason by remember { mutableStateOf("") }
    var warnTarget by remember { mutableStateOf<User?>(null) }
    var warnReason by remember { mutableStateOf("") }
    var resolveTarget by remember { mutableStateOf<AdminReport?>(null) }
    var resolveStatus by remember { mutableStateOf("resolved") }
    var resolveText by remember { mutableStateOf("") }

    fun loadAll() {
        scope.launch {
            loading = true
            error = null
            val capsResult = app.adminRepository.capabilities()
            capsResult.onFailure {
                error = friendlyError(it, "Не удалось получить права администратора")
                loading = false
                return@launch
            }
            val current = capsResult.getOrThrow()
            caps = current

            if (current.canManageReports || current.canViewUsers) {
                app.adminRepository.reports()
                    .onSuccess { reports = it }
                    .onFailure { error = friendlyError(it, "Не удалось загрузить жалобы") }
            }
            if (current.canViewUsers) {
                app.adminRepository.users()
                    .onSuccess { users = it }
                    .onFailure { error = friendlyError(it, "Не удалось загрузить пользователей") }
            }
            if (current.canViewAudit) {
                app.adminRepository.audit()
                    .onSuccess { audit = it }
                    .onFailure { error = friendlyError(it, "Не удалось загрузить аудит") }
            }
            loading = false
        }
    }

    LaunchedEffect(Unit) { loadAll() }

    val currentCaps = caps
    val canAct = { user: User ->
        currentCaps != null &&
            currentCaps!!.weight > roleWeight(user.role) &&
            user.role != "owner"
    }

    fun ban(user: User, banned: Boolean) {
        val reason = if (banned) "Нарушение правил" else null
        busy = true
        scope.launch {
            app.adminRepository.setBan(user.id, banned, reason)
                .onSuccess {
                    users = users.map { if (it.id == user.id) it.copy(isBanned = banned) else it }
                    message = if (banned) "Пользователь забанен" else "Пользователь разбанен"
                }
                .onFailure { error = friendlyError(it, "Не удалось изменить бан") }
            busy = false
        }
    }

    fun applyMute() {
        val target = muteTarget ?: return
        if (muteMinutes != 0 && muteReason.isBlank()) {
            error = "Укажите причину мута"
            return
        }
        busy = true
        scope.launch {
            app.adminRepository.setMute(target.id, muteMinutes, muteReason)
                .onSuccess {
                    muteTarget = null
                    message = if (muteMinutes == 0) "Мут снят" else "Мут выдан"
                    loadAll()
                }
                .onFailure { error = friendlyError(it, "Не удалось изменить мут") }
            busy = false
        }
    }

    fun applyWarn() {
        val target = warnTarget ?: return
        if (warnReason.isBlank()) {
            error = "Укажите причину предупреждения"
            return
        }
        busy = true
        scope.launch {
            app.adminRepository.warn(target.id, warnReason)
                .onSuccess {
                    warnTarget = null
                    message = "Предупреждение выдано"
                }
                .onFailure { error = friendlyError(it, "Не удалось выдать предупреждение") }
            busy = false
        }
    }

    fun applyReport(status: String, report: AdminReport, note: String?) {
        busy = true
        scope.launch {
            app.adminRepository.setReportStatus(report.id, status, note)
                .onSuccess {
                    reports = reports.map { if (it.id == report.id) it.copy(status = status, resolution = note) else it }
                    resolveTarget = null
                    message = "Жалоба обновлена"
                }
                .onFailure { error = friendlyError(it, "Не удалось обновить жалобу") }
            busy = false
        }
    }

    val filteredUsers = users.filter { user ->
        search.isBlank() ||
            user.username?.contains(search, ignoreCase = true) == true ||
            user.displayName?.contains(search, ignoreCase = true) == true
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                title = {
                    Column {
                        Text("Администрирование", fontWeight = FontWeight.SemiBold)
                        caps?.let {
                            Text(
                                it.badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { loadAll() }, enabled = !loading) {
                        Icon(Icons.Default.Refresh, contentDescription = "Обновить")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                    actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        },
        modifier = Modifier.background(
            Brush.verticalGradient(
                listOf(Color(0xFF08130F), MaterialTheme.colorScheme.background, Color(0xFF081018))
            )
        )
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            message?.let {
                Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
            }

            if (loading || caps == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
                return@Column
            }

            val activeCaps = caps!!

            if (!activeCaps.isStaff) {
                Text(
                    "Раздел доступен только команде Cipher Talk.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                return@Column
            }

            if (activeCaps.readOnly) {
                Text(
                    "Роль «Помощник»: доступ только для чтения.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AdminTab.entries.forEach { item ->
                    val allowed = when (item) {
                        AdminTab.REPORTS -> true
                        AdminTab.USERS -> activeCaps.canViewUsers
                        AdminTab.AUDIT -> activeCaps.canViewAudit
                    }
                    if (!allowed) return@forEach
                    FilterChip(
                        selected = tab == item,
                        onClick = { tab = item },
                        shape = RoundedCornerShape(12.dp),
                        label = { Text(item.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            when (tab) {
                AdminTab.REPORTS -> ReportsTab(
                    caps = activeCaps,
                    reports = reports,
                    onStart = { report -> applyReport("reviewing", report, null) },
                    onResolve = { report, status ->
                        resolveTarget = report
                        resolveStatus = status
                        resolveText = ""
                    }
                )

                AdminTab.USERS -> UsersTab(
                    caps = activeCaps,
                    users = filteredUsers,
                    search = search,
                    onSearch = { search = it },
                    canAct = canAct,
                    busy = busy,
                    onBan = { user, banned -> ban(user, banned) },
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

                AdminTab.AUDIT -> AuditTab(entries = audit)
            }
        }
    }

    muteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { if (!busy) muteTarget = null },
            title = { Text("Мут @${target.username ?: "user"}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val options = listOf(
                        0 to "Снять",
                        60 to "1 час",
                        1440 to "24 часа",
                        10080 to "7 дней",
                        -1 to "Навсегда"
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        options.forEach { (minutes, label) ->
                            FilterChip(
                                selected = muteMinutes == minutes,
                                onClick = { muteMinutes = minutes },
                                label = { Text(label) }
                            )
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
                        if (muteMinutes < 0 && (caps?.weight ?: 0) < 60) {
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
                TextButton(onClick = ::applyMute, enabled = !busy) { Text("Применить") }
            },
            dismissButton = {
                TextButton(onClick = { muteTarget = null }, enabled = !busy) { Text("Отмена") }
            }
        )
    }

    warnTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { if (!busy) warnTarget = null },
            title = { Text("Предупреждение @${target.username ?: "user"}") },
            text = {
                OutlinedTextField(
                    value = warnReason,
                    onValueChange = { warnReason = it.take(300) },
                    label = { Text("Причина") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = ::applyWarn, enabled = !busy) { Text("Выдать") }
            },
            dismissButton = {
                TextButton(onClick = { warnTarget = null }, enabled = !busy) { Text("Отмена") }
            }
        )
    }

    resolveTarget?.let { report ->
        AlertDialog(
            onDismissRequest = { if (!busy) resolveTarget = null },
            title = { Text(if (resolveStatus == "resolved") "Решить жалобу" else "Отклонить жалобу") },
            text = {
                OutlinedTextField(
                    value = resolveText,
                    onValueChange = { resolveText = it.take(2000) },
                    label = { Text("Комментарий (необязательно)") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { applyReport(resolveStatus, report, resolveText.ifBlank { null }) },
                    enabled = !busy
                ) { Text("Подтвердить") }
            },
            dismissButton = {
                TextButton(onClick = { resolveTarget = null }, enabled = !busy) { Text("Отмена") }
            }
        )
    }
}

@Composable
private fun ReportsTab(
    caps: AdminCapabilities,
    reports: List<AdminReport>,
    onStart: (AdminReport) -> Unit,
    onResolve: (AdminReport, String) -> Unit
) {
    if (reports.isEmpty()) {
        Text(
            "Жалоб пока нет.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(reports, key = { it.id }) { report ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                border = BorderStroke(1.dp, CipherLine),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            REPORT_REASON[report.reason] ?: report.reason,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            REPORT_STATUS[report.status] ?: report.status,
                            style = MaterialTheme.typography.labelSmall,
                            color = when (report.status) {
                                "resolved" -> MaterialTheme.colorScheme.primary
                                "dismissed" -> MaterialTheme.colorScheme.onSurfaceVariant
                                else -> MaterialTheme.colorScheme.tertiary
                            }
                        )
                    }
                    Text(
                        "Автор: ${short(report.reporterId)} → цель: ${short(report.reportedId)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    report.details?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    }
                    report.resolution?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            "Решение: $it",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    report.createdAt?.let {
                        Text(
                            formatTime(it),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (caps.canManageReports && report.status in setOf("open", "reviewing")) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (report.status == "open") {
                                TextButton(onClick = { onStart(report) }) { Text("В работу") }
                            }
                            TextButton(onClick = { onResolve(report, "resolved") }) { Text("Решить") }
                            TextButton(onClick = { onResolve(report, "dismissed") }) { Text("Отклонить") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UsersTab(
    caps: AdminCapabilities,
    users: List<User>,
    search: String,
    onSearch: (String) -> Unit,
    canAct: (User) -> Boolean,
    busy: Boolean,
    onBan: (User, Boolean) -> Unit,
    onMute: (User) -> Unit,
    onWarn: (User) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = search,
            onValueChange = onSearch,
            label = { Text("Поиск по имени или @username") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(users, key = { it.id }) { user ->
                val act = canAct(user)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                    border = BorderStroke(1.dp, CipherLine),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                user.displayName ?: "@${user.username ?: "user"}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                ROLE_LABEL[user.role] ?: user.role,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.weight(1f))
                            if (user.isBanned) {
                                Text(
                                    "забанен",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        Text(
                            "@${user.username ?: "—"} · ${user.tier}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!user.mutedUntil.isNullOrBlank()) {
                            Text(
                                "мут до ${formatTime(user.mutedUntil)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }

                        if (act && (caps.canBan || caps.canMute || caps.canWarn)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (caps.canBan) {
                                    TextButton(
                                        onClick = { onBan(user, !user.isBanned) },
                                        enabled = !busy
                                    ) { Text(if (user.isBanned) "Разбанить" else "Забанить") }
                                }
                                if (caps.canMute) {
                                    TextButton(onClick = { onMute(user) }, enabled = !busy) { Text("Мут") }
                                }
                                if (caps.canWarn) {
                                    TextButton(onClick = { onWarn(user) }, enabled = !busy) { Text("Предупредить") }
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
private fun AuditTab(entries: List<AdminAuditEntry>) {
    if (entries.isEmpty()) {
        Text(
            "Записей пока нет.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(entries, key = { it.id }) { entry ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                border = BorderStroke(1.dp, CipherLine),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

private fun short(id: String): String = if (id.length <= 8) id else id.take(8)

private fun formatTime(value: String?): String {
    if (value.isNullOrBlank()) return "—"
    return value.replace('T', ' ').take(16)
}
