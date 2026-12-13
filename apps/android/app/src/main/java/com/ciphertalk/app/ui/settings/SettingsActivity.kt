package com.ciphertalk.app.ui.settings

import com.ciphertalk.app.ui.common.LocalizedActivity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.ciphertalk.app.BuildConfig
import com.ciphertalk.app.CipherTalkApp
import com.ciphertalk.app.R
import com.ciphertalk.app.domain.models.User
import com.ciphertalk.app.domain.models.UserSession
import com.ciphertalk.app.ui.announcements.AnnouncementStore
import com.ciphertalk.app.ui.announcements.UpdatesActivity
import com.ciphertalk.app.ui.auth.LoginActivity
import com.ciphertalk.app.ui.chat.InboxStore
import com.ciphertalk.app.ui.common.AppLanguage
import com.ciphertalk.app.ui.common.friendlyError
import com.ciphertalk.app.ui.security.PinLockGate
import com.ciphertalk.app.ui.security.PinLockStore
import com.ciphertalk.app.ui.theme.CipherLine
import com.ciphertalk.app.ui.theme.CipherTalkTheme
import kotlinx.coroutines.launch

private val ROLE_LABEL = mapOf(
    "owner" to "Владелец",
    "super_admin" to "Гл. админ",
    "admin" to "Админ",
    "moderator" to "Модератор",
    "helper" to "Помощник",
    "user" to "User"
)

private val TIER_LABEL = mapOf(
    "free" to "Базовый",
    "plus" to "Расширенный",
    "elite" to "Полный"
)

private val VISIBILITY = listOf(
    "all" to "Все",
    "contacts" to "Контакты",
    "nobody" to "Никто"
)

private val DM_POLICY = listOf(
    "all" to "Все",
    "username" to "По username"
)

private val AUTO_DELETE = listOf(
    0 to "Выключено",
    24 to "24 часа",
    168 to "7 дней",
    720 to "30 дней"
)

/** Настройки: аккаунт, безопасность, приватность, данные и приложение. */
class SettingsActivity : LocalizedActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CipherTalkTheme {
                PinLockGate {
                    SettingsScreen(onBack = { finish() })
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as CipherTalkApp
    val scope = rememberCoroutineScope()

    var user by remember { mutableStateOf<User?>(null) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    var onlineVisibility by remember { mutableStateOf("all") }
    var showLastSeen by remember { mutableStateOf(true) }
    var dmPolicy by remember { mutableStateOf("all") }
    var autoDeleteHours by remember { mutableStateOf(0) }
    var privacyDirty by remember { mutableStateOf(false) }

    var compactChats by remember { mutableStateOf(AppSettingsStore.compactChats(context)) }
    var hidePreviews by remember { mutableStateOf(AppSettingsStore.hidePreviews(context)) }

    var sessions by remember { mutableStateOf<List<UserSession>>(emptyList()) }
    var sessionsError by remember { mutableStateOf<String?>(null) }
    var sessionsLoading by remember { mutableStateOf(true) }

    var pinEnabled by remember { mutableStateOf(PinLockStore.isEnabled(context)) }
    var showPinDialog by remember { mutableStateOf(false) }
    var pinValue by remember { mutableStateOf("") }
    var pinConfirm by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }

    var showPasswordDialog by remember { mutableStateOf(false) }
    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var passwordError by remember { mutableStateOf<String?>(null) }

    var showClearDialog by remember { mutableStateOf(false) }
    var showSignOutOthersDialog by remember { mutableStateOf(false) }

    var language by remember { mutableStateOf(AppLanguage.current(context)) }
    var showLanguageDialog by remember { mutableStateOf(false) }

    // Обращение в поддержку.
    var showSupportDialog by remember { mutableStateOf(false) }
    var supportExpanded by remember { mutableStateOf(false) }
    var supportSubject by remember { mutableStateOf("Баг") }
    var supportMessage by remember { mutableStateOf("") }
    var supportSending by remember { mutableStateOf(false) }
    var supportError by remember { mutableStateOf<String?>(null) }

    suspend fun loadSessions() {
        sessionsLoading = true
        app.sessionRepository.list()
            .onSuccess { sessions = it }
            .onFailure { sessionsError = friendlyError(it, "Не удалось получить сессии") }
        sessionsLoading = false
    }

    LaunchedEffect(Unit) {
        app.authRepository.ensureProfile()
            .onSuccess {
                user = it
                onlineVisibility = it.onlineVisibility
                showLastSeen = it.showLastSeen
                dmPolicy = it.dmPolicy
                autoDeleteHours = it.autoDeleteHours
            }
            .onFailure { error = friendlyError(it, "Не удалось загрузить профиль") }
        app.sessionRepository.register().onFailure {
            sessionsError = friendlyError(it, "Не удалось зарегистрировать сессию")
        }
        loadSessions()
        loading = false
    }

    fun savePrivacy() {
        val current = user ?: return
        busy = true
        error = null
        message = null
        scope.launch {
            app.profileRepository.savePrivacy(
                userId = current.id,
                onlineVisibility = onlineVisibility,
                showLastSeen = showLastSeen,
                dmPolicy = dmPolicy,
                autoDeleteHours = autoDeleteHours
            )
                .onSuccess {
                    user = current.copy(
                        onlineVisibility = onlineVisibility,
                        showLastSeen = showLastSeen,
                        dmPolicy = dmPolicy,
                        autoDeleteHours = autoDeleteHours
                    )
                    privacyDirty = false
                    message = "Приватность сохранена"
                }
                .onFailure { error = friendlyError(it, "Не удалось сохранить приватность") }
            busy = false
        }
    }

    fun signOut() {
        scope.launch {
            InboxStore.reset(context)
            AnnouncementStore.reset(context)
            AppSettingsStore.reset(context)
            app.sessionRepository.reset()
            app.authRepository.signOut()
            context.startActivity(
                Intent(context, LoginActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            )
        }
    }

    fun openUrl(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    val role = user?.role?.takeIf { it.isNotBlank() } ?: if (user?.isAdmin == true) "admin" else "user"
    val isStaff = role != "user"

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                title = { Text("Настройки", fontWeight = FontWeight.SemiBold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        },
        modifier = Modifier.background(
            Brush.verticalGradient(
                listOf(Color(0xFF08130F), MaterialTheme.colorScheme.background, Color(0xFF081018))
            )
        )
    ) { padding ->
        if (loading) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            message?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }

            SectionLabel("Аккаунт")
            SettingsCard {
                LinkRow(
                    title = "Профиль",
                    subtitle = "@${user?.username ?: "—"} · ${user?.displayName ?: "имя"}"
                ) {
                    context.startActivity(Intent(context, com.ciphertalk.app.ui.profile.ProfileActivity::class.java))
                }
                Divider()
                SettingsRow("Email", app.authRepository.currentEmail ?: "—")
                Divider()
                SettingsRow("Уровень", TIER_LABEL[user?.tier] ?: user?.tier ?: "Базовый")
                Divider()
                SettingsRow("Роль", ROLE_LABEL[role] ?: role)
            }

            SectionLabel("Безопасность")
            SettingsCard {
                Text(
                    text = "Устройства и сессии",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
                when {
                    sessionsLoading -> Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.Center
                    ) { CircularProgressIndicator(modifier = Modifier.size(20.dp)) }

                    sessionsError != null -> Text(
                        sessionsError ?: "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )

                    sessions.isEmpty() -> Text(
                        "Список сессий появится после обновления сервера.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )

                    else -> sessions.forEach { session ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    session.deviceName ?: "Устройство",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    "${session.platform ?: "android"} · ${session.ip ?: "—"} · ${session.lastSeenAt ?: session.createdAt ?: ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (session.id == app.sessionRepository.currentId()) {
                                Text(
                                    "Это устройство",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                TextButton(
                                    onClick = {
                                        scope.launch {
                                            app.sessionRepository.revoke(session.id)
                                                .onSuccess { loadSessions() }
                                                .onFailure { error = friendlyError(it, "Не удалось завершить сессию") }
                                        }
                                    }
                                ) { Text("Завершить") }
                            }
                        }
                        Divider()
                    }
                }
                LinkRow(
                    title = "Завершить другие сессии",
                    subtitle = "Выйти на всех устройствах, кроме этого"
                ) { showSignOutOthersDialog = true }
                Divider()
                LinkRow(
                    title = if (pinEnabled) "PIN-код включён" else "PIN-код приложения",
                    subtitle = if (pinEnabled) "Спросить при возврате в приложение" else "Защитить приложение четырьмя цифрами"
                ) { if (pinEnabled) showPinDialog = true else { pinValue = ""; pinConfirm = ""; showPinDialog = true } }
                Divider()
                SwitchRow(
                    title = "Двухфакторная аутентификация",
                    subtitle = "TOTP — скоро",
                    checked = false,
                    enabled = false,
                    onCheckedChange = {}
                )
                Divider()
                LinkRow("Сменить пароль", "Новый пароль для входа") {
                    currentPassword = ""
                    newPassword = ""
                    passwordError = null
                    showPasswordDialog = true
                }
            }

            SectionLabel("Приватность")
            SettingsCard {
                Text(
                    "Кто видит «в сети»",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 14.dp, top = 12.dp)
                )
                ChipRow(VISIBILITY, onlineVisibility) {
                    onlineVisibility = it
                    privacyDirty = true
                }
                Divider()
                SwitchRow(
                    title = "Показывать последний визит",
                    subtitle = "Собеседники видят время активности",
                    checked = showLastSeen,
                    onCheckedChange = { showLastSeen = it; privacyDirty = true }
                )
                Divider()
                Text(
                    "Кто может написать первым",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 14.dp, top = 12.dp)
                )
                ChipRow(DM_POLICY, dmPolicy) {
                    dmPolicy = it
                    privacyDirty = true
                }
                Divider()
                Text(
                    "Автоудаление сообщений",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 14.dp, top = 12.dp)
                )
                ChipRow(AUTO_DELETE.map { it.first.toString() to it.second }, autoDeleteHours.toString()) {
                    autoDeleteHours = it.toIntOrNull() ?: 0
                    privacyDirty = true
                }
                Button(
                    onClick = ::savePrivacy,
                    enabled = privacyDirty && !busy,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(14.dp)
                ) { Text(if (busy) "Сохраняем…" else "Сохранить приватность") }
            }

            SectionLabel("Чаты и вид")
            SettingsCard {
                SwitchRow(
                    title = "Компактные чаты",
                    subtitle = "Меньше отступов в списке",
                    checked = compactChats,
                    onCheckedChange = {
                        compactChats = it
                        AppSettingsStore.setCompactChats(context, it)
                    }
                )
                Divider()
                SwitchRow(
                    title = "Скрывать превью",
                    subtitle = "Не показывать текст последнего сообщения",
                    checked = hidePreviews,
                    onCheckedChange = {
                        hidePreviews = it
                        AppSettingsStore.setHidePreviews(context, it)
                    }
                )
            }

            SectionLabel("Данные")
            SettingsCard {
                LinkRow(
                    title = androidx.compose.ui.res.stringResource(R.string.my_stickers),
                    subtitle = androidx.compose.ui.res.stringResource(R.string.my_stickers_subtitle)
                ) {
                    context.startActivity(
                        Intent(context, com.ciphertalk.app.ui.stickers.StickerManagerActivity::class.java)
                    )
                }
                Divider()
                LinkRow("Очистить локальные данные", "Непрочитанные, закреплённые и скрытые объявления") {
                    showClearDialog = true
                }
            }

            SectionLabel("Язык")
            SettingsCard {
                LinkRow(
                    title = androidx.compose.ui.res.stringResource(R.string.language_title),
                    subtitle = AppLanguage.label(context)
                ) {
                    language = AppLanguage.current(context)
                    showLanguageDialog = true
                }
            }

            SectionLabel("Сервис")
            SettingsCard {
                LinkRow("Обратиться в поддержку", "Баг, идея или другой вопрос — команда ответит в приложении") {
                    supportSubject = "Баг"
                    supportMessage = ""
                    supportError = null
                    showSupportDialog = true
                }
            }

            SectionLabel("Обновления")
            SettingsCard {
                LinkRow("Обновления и тех. работы", "Объявления команды Cipher Talk") {
                    context.startActivity(Intent(context, UpdatesActivity::class.java))
                }
            }

            SectionLabel("О приложении")
            SettingsCard {
                SettingsRow("Версия", BuildConfig.VERSION_NAME)
                Divider()
                SettingsRow("Связь", "TLS 1.3")
                Divider()
                SettingsRow("Сквозное шифрование", "В планах")
                Divider()
                LinkRow("Сайт проекта", "cipher-talk-sigma.vercel.app") {
                    openUrl("https://cipher-talk-sigma.vercel.app/")
                }
                Divider()
                LinkRow("Политика конфиденциальности", "Как мы обращаемся с данными") {
                    openUrl("https://cipher-talk-sigma.vercel.app/legal/privacy/")
                }
                Divider()
                LinkRow("Модель угроз", "Что защищено, а что нет") {
                    openUrl("https://cipher-talk-sigma.vercel.app/threat-model/")
                }
            }

            if (isStaff) {
                SectionLabel("Администрирование")
                SettingsCard {
                    LinkRow(
                        title = "Панель администратора",
                        subtitle = "Жалобы, пользователи и аудит"
                    ) {
                        context.startActivity(Intent(context, com.ciphertalk.app.ui.admin.AdminActivity::class.java))
                    }
                }
            }

            Text(
                text = "MVP: сообщения хранятся на сервере в открытом виде. " +
                    "Связь защищена TLS 1.3, сквозное шифрование — в планах.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedButton(
                onClick = ::signOut,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ExitToApp,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text("Выйти из аккаунта", color = MaterialTheme.colorScheme.error)
            }

            Spacer(Modifier.height(20.dp))
        }
    }

    if (showSupportDialog) {
        AlertDialog(
            onDismissRequest = { if (!supportSending) showSupportDialog = false },
            title = { Text("Обратиться в поддержку") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ExposedDropdownMenuBox(
                        expanded = supportExpanded,
                        onExpandedChange = { if (!supportSending) supportExpanded = it }
                    ) {
                        OutlinedTextField(
                            value = supportSubject,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Тема") },
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = supportExpanded)
                            },
                            enabled = !supportSending,
                            modifier = Modifier
                                .menuAnchor()
                                .fillMaxWidth()
                        )
                        DropdownMenu(
                            expanded = supportExpanded,
                            onDismissRequest = { supportExpanded = false }
                        ) {
                            listOf("Баг", "Идея", "Другое").forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option) },
                                    onClick = {
                                        supportSubject = option
                                        supportExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = supportMessage,
                        onValueChange = { supportMessage = it.take(8000) },
                        label = { Text("Сообщение") },
                        placeholder = { Text("Опишите, что произошло") },
                        enabled = !supportSending,
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )

                    supportError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        supportError = null
                        supportSending = true
                        scope.launch {
                            val userId = app.authRepository.currentUserId.orEmpty()
                            app.supportRepository.submit(userId, supportSubject, supportMessage)
                                .onSuccess {
                                    showSupportDialog = false
                                    supportMessage = ""
                                    Toast.makeText(
                                        context,
                                        "Обращение отправлено. Мы свяжемся с вами",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                                .onFailure {
                                    supportError = friendlyError(it, "Не удалось отправить обращение")
                                }
                            supportSending = false
                        }
                    },
                    enabled = !supportSending && supportMessage.isNotBlank()
                ) {
                    Text(if (supportSending) "Отправляем…" else "Отправить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSupportDialog = false }, enabled = !supportSending) {
                    Text("Отмена")
                }
            }
        )
    }

    if (showLanguageDialog) {
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            title = { Text(androidx.compose.ui.res.stringResource(R.string.language_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val options = listOf(
                        AppLanguage.SYSTEM to androidx.compose.ui.res.stringResource(R.string.language_system),
                        AppLanguage.RU to androidx.compose.ui.res.stringResource(R.string.language_ru),
                        AppLanguage.EN to androidx.compose.ui.res.stringResource(R.string.language_en)
                    )
                    options.forEach { (code, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    AppLanguage.set(context, code)
                                    language = code
                                    showLanguageDialog = false
                                    (context as? android.app.Activity)?.recreate()
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = language == code,
                                onClick = {
                                    AppLanguage.set(context, code)
                                    language = code
                                    showLanguageDialog = false
                                    (context as? android.app.Activity)?.recreate()
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Text(
                        "Текст интерфейса переключается по мере перевода. " +
                            "Системный язык берётся из настроек Android.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguageDialog = false }) { Text("Закрыть") }
            }
        )
    }

    if (showPinDialog) {
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text(if (pinEnabled) "Отключить PIN-код?" else "Новый PIN-код") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (pinEnabled) {
                        Text("Приложение перестанет спрашивать PIN при возврате.")
                    } else {
                        Text("Четыре цифры. Хранится только хеш на этом устройстве.")
                        OutlinedTextField(
                            value = pinValue,
                            onValueChange = { pinValue = it.filter(Char::isDigit).take(4) },
                            label = { Text("PIN") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation()
                        )
                        OutlinedTextField(
                            value = pinConfirm,
                            onValueChange = { pinConfirm = it.filter(Char::isDigit).take(4) },
                            label = { Text("Повторите PIN") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation()
                        )
                    }
                    pinError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (pinEnabled) {
                        PinLockStore.clear(context)
                        pinEnabled = false
                        showPinDialog = false
                        message = "PIN-код отключён"
                    } else {
                        when {
                            pinValue.length != 4 -> pinError = "Введите 4 цифры"
                            pinValue != pinConfirm -> pinError = "PIN-коды не совпадают"
                            else -> {
                                PinLockStore.setPin(context, pinValue)
                                pinEnabled = true
                                showPinDialog = false
                                message = "PIN-код включён"
                            }
                        }
                    }
                }) { Text(if (pinEnabled) "Отключить" else "Включить") }
            },
            dismissButton = { TextButton(onClick = { showPinDialog = false }) { Text("Отмена") } }
        )
    }

    if (showPasswordDialog) {
        AlertDialog(
            onDismissRequest = { showPasswordDialog = false },
            title = { Text("Сменить пароль") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = currentPassword,
                        onValueChange = { currentPassword = it },
                        label = { Text("Текущий пароль") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation()
                    )
                    OutlinedTextField(
                        value = newPassword,
                        onValueChange = { newPassword = it },
                        label = { Text("Новый пароль") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation()
                    )
                    passwordError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        app.authRepository.changePassword(currentPassword, newPassword)
                            .onSuccess {
                                showPasswordDialog = false
                                message = "Пароль изменён"
                            }
                            .onFailure { passwordError = friendlyError(it, "Не удалось сменить пароль") }
                    }
                }) { Text("Сохранить") }
            },
            dismissButton = { TextButton(onClick = { showPasswordDialog = false }) { Text("Отмена") } }
        )
    }

    if (showSignOutOthersDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutOthersDialog = false },
            title = { Text("Завершить другие сессии?") },
            text = { Text("Все остальные устройства выйдут из аккаунта. Текущее останется.") },
            confirmButton = {
                TextButton(onClick = {
                    showSignOutOthersDialog = false
                    scope.launch {
                        app.authRepository.signOutOthers()
                            .onSuccess {
                                app.sessionRepository.revokeOthers()
                                loadSessions()
                                message = "Другие сессии завершены"
                            }
                            .onFailure { error = friendlyError(it, "Не удалось завершить сессии") }
                    }
                }) { Text("Завершить") }
            },
            dismissButton = { TextButton(onClick = { showSignOutOthersDialog = false }) { Text("Отмена") } }
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Очистить локальные данные?") },
            text = { Text("Сбросятся непрочитанные, закреплённые чаты и скрытые объявления. Сообщения на сервере останутся.") },
            confirmButton = {
                TextButton(onClick = {
                    InboxStore.reset(context)
                    AnnouncementStore.reset(context)
                    AppSettingsStore.reset(context)
                    compactChats = false
                    hidePreviews = false
                    showClearDialog = false
                    message = "Локальные данные очищены"
                }) { Text("Очистить") }
            },
            dismissButton = { TextButton(onClick = { showClearDialog = false }) { Text("Отмена") } }
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
    )
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
        border = BorderStroke(1.dp, CipherLine),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column { content() }
    }
}

@Composable
private fun Divider() {
    HorizontalDivider(color = CipherLine)
}

@Composable
private fun SettingsRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
private fun LinkRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(
            Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun ChipRow(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (value, label) ->
            FilterChip(
                selected = selected == value,
                onClick = { onSelect(value) },
                shape = RoundedCornerShape(12.dp),
                label = { Text(label) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    }
}
