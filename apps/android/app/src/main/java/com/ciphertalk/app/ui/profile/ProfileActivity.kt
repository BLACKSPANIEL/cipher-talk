package com.ciphertalk.app.ui.profile

import android.content.Intent
import android.net.Uri
import android.os.Bundle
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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ciphertalk.app.BuildConfig
import com.ciphertalk.app.CipherTalkApp
import com.ciphertalk.app.domain.USERNAME_REGEX
import com.ciphertalk.app.domain.models.User
import com.ciphertalk.app.domain.normalizeUsername
import com.ciphertalk.app.ui.announcements.AnnouncementStore
import com.ciphertalk.app.ui.announcements.UpdatesActivity
import com.ciphertalk.app.ui.auth.LoginActivity
import com.ciphertalk.app.ui.chat.InboxStore
import com.ciphertalk.app.ui.common.friendlyError
import com.ciphertalk.app.ui.settings.AppSettingsStore
import com.ciphertalk.app.ui.theme.BrandGradient
import com.ciphertalk.app.ui.theme.CipherLine
import com.ciphertalk.app.ui.theme.CipherTalkTheme
import kotlinx.coroutines.launch

private val STATUS_OPTIONS = listOf(
    "online" to "Онлайн",
    "away" to "Отошёл",
    "offline" to "Не в сети"
)

// Внутренние значения free/plus/elite остаются в базе, но в интерфейсе
// используются нейтральные названия уровней без маркетингового деления.
private val TIER_LABELS = mapOf(
    "free" to "Базовый",
    "plus" to "Расширенный",
    "elite" to "Полный"
)

/** Профиль и настройки: username, статус, подключение, выход. */
class ProfileActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            CipherTalkTheme {
                ProfileScreen(onBack = { finish() })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as CipherTalkApp
    val scope = rememberCoroutineScope()

    var user by remember { mutableStateOf<User?>(null) }
    var displayName by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var compactChats by remember { mutableStateOf(AppSettingsStore.compactChats(context)) }
    var hidePreviews by remember { mutableStateOf(AppSettingsStore.hidePreviews(context)) }
    var showClearDialog by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val email = app.authRepository.currentEmail ?: ""

    LaunchedEffect(Unit) {
        app.authRepository.ensureProfile()
            .onSuccess {
                user = it
                displayName = it.displayName.orEmpty().ifBlank { it.username.orEmpty() }
                username = it.username.orEmpty()
                status = it.status?.takeIf { value -> value in STATUS_OPTIONS.map { it.first } }
                    ?: "online"
            }
            .onFailure { error = friendlyError(it, "Не удалось загрузить профиль") }
        loading = false
    }

    val save: () -> Unit = {
        val current = user
        val name = normalizeUsername(username)

        when {
            current == null -> error = "Профиль ещё не загружен"
            !USERNAME_REGEX.matches(name) ->
                error = "Username: 3–32 символа, только a-z, 0-9 и _"
            else -> {
                saving = true
                error = null
                message = null

                val next = current.copy(
                    displayName = displayName.trim().take(64).ifBlank { name },
                    username = name,
                    status = status.ifBlank { "online" }
                )

                scope.launch {
                    app.profileRepository.save(next)
                        .onSuccess {
                            user = next
                            username = name
                            displayName = next.displayName.orEmpty()
                            message = "Сохранено"
                        }
                        .onFailure { error = friendlyError(it, "Не удалось сохранить") }
                    saving = false
                }
            }
        }
    }

    val signOut: () -> Unit = {
        scope.launch {
            InboxStore.reset(context)
            AnnouncementStore.reset(context)
            AppSettingsStore.reset(context)
            app.authRepository.signOut()
            context.startActivity(
                Intent(context, LoginActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            )
        }
    }

    val openUrl: (String) -> Unit = { url ->
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    val statusLabel = STATUS_OPTIONS.firstOrNull { it.first == status }?.second ?: status
    val initial = (username.ifBlank { email }).firstOrNull()?.uppercase() ?: "?"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF08130F),
                        MaterialTheme.colorScheme.background,
                        Color(0xFF081018)
                    )
                )
            )
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Назад"
                            )
                        }
                    },
                    title = { Text("Профиль", fontWeight = FontWeight.SemiBold) },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                        navigationIconContentColor = MaterialTheme.colorScheme.onBackground
                    )
                )
            }
        ) { padding ->
            if (loading) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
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
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, CipherLine),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(92.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(BrandGradient)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = initial,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF052015)
                            )
                        }

                        Spacer(Modifier.height(12.dp))

                        Text(
                            text = "@${username.ifBlank { "user" }}",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )

                        Text(
                            text = email,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(Modifier.height(10.dp))

                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = statusLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                SectionLabel("Аккаунт")

                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it.take(64) },
                    label = { Text("Отображаемое имя") },
                    supportingText = { Text("Как вас показывать в профиле") },
                    singleLine = true,
                    enabled = !saving,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username") },
                    supportingText = { Text("Латиница, цифры и _, от 3 до 32 символов") },
                    singleLine = true,
                    enabled = !saving,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Статус",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    STATUS_OPTIONS.forEach { (value, label) ->
                        FilterChip(
                            selected = status == value,
                            onClick = { status = value },
                            enabled = !saving,
                            shape = RoundedCornerShape(12.dp),
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }

                message?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                error?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Button(
                    onClick = save,
                    enabled = !saving,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text(if (saving) "Сохраняем…" else "Сохранить", fontWeight = FontWeight.SemiBold)
                }

                SectionLabel("Внешний вид")

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                    border = BorderStroke(1.dp, CipherLine),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        SettingsSwitchRow(
                            title = "Компактные чаты",
                            subtitle = "Меньше отступов в списке чатов",
                            checked = compactChats,
                            onCheckedChange = {
                                compactChats = it
                                AppSettingsStore.setCompactChats(context, it)
                            }
                        )
                        HorizontalDivider(color = CipherLine)
                        SettingsSwitchRow(
                            title = "Скрывать превью",
                            subtitle = "Не показывать текст последнего сообщения",
                            checked = hidePreviews,
                            onCheckedChange = {
                                hidePreviews = it
                                AppSettingsStore.setHidePreviews(context, it)
                            }
                        )
                    }
                }

                SectionLabel("Сервис")

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                    border = BorderStroke(1.dp, CipherLine),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        LinkRow(
                            title = "Обновления и тех. работы",
                            subtitle = "Объявления от команды Cipher Talk",
                            onClick = {
                                context.startActivity(
                                    Intent(context, UpdatesActivity::class.java)
                                )
                            }
                        )
                        HorizontalDivider(color = CipherLine)
                        LinkRow(
                            title = "Сайт проекта",
                            subtitle = "ciphertalk.app",
                            onClick = { openUrl("https://ciphertalk.app") }
                        )
                        HorizontalDivider(color = CipherLine)
                        LinkRow(
                            title = "Политика конфиденциальности",
                            subtitle = "Как мы обращаемся с данными",
                            onClick = { openUrl("https://ciphertalk.app/legal/privacy/") }
                        )
                    }
                }

                SectionLabel("Данные")

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                    border = BorderStroke(1.dp, CipherLine),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    LinkRow(
                        title = "Очистить локальные данные",
                        subtitle = "Непрочитанные, закреплённые чаты и скрытые объявления",
                        onClick = { showClearDialog = true }
                    )
                }

                SectionLabel("Приложение")

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                    border = BorderStroke(1.dp, CipherLine),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        SettingsRow("Версия", BuildConfig.VERSION_NAME)
                        HorizontalDivider(color = CipherLine)
                        SettingsRow("Email", email.ifBlank { "—" })
                        HorizontalDivider(color = CipherLine)
                        SettingsRow("ID", user?.id?.take(8)?.plus("…") ?: "—")
                        HorizontalDivider(color = CipherLine)
                        SettingsRow("Сервер", serverHost())
                        HorizontalDivider(color = CipherLine)
                        SettingsRow("Шифрование", "TLS · E2E позже")
                        HorizontalDivider(color = CipherLine)
                        SettingsRow(
                            "Уровень",
                            user?.tier?.let { TIER_LABELS[it] ?: it } ?: "Базовый"
                        )
                        HorizontalDivider(color = CipherLine)
                        SettingsRow(
                            "Роль",
                            if (user?.isAdmin == true) "Администратор" else "Пользователь"
                        )
                    }
                }

                Text(
                    text = "MVP: сообщения хранятся на сервере в открытом виде. " +
                        "Группы, файлы и звонки появятся позже.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                )

                OutlinedButton(
                    onClick = signOut,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ExitToApp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Выйти из аккаунта",
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Очистить локальные данные?") },
            text = {
                Text(
                    "Будут сброшены непрочитанные, закреплённые чаты и скрытые " +
                        "объявления. Сообщения на сервере останутся."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        InboxStore.reset(context)
                        AnnouncementStore.reset(context)
                        AppSettingsStore.reset(context)
                        compactChats = false
                        hidePreviews = false
                        showClearDialog = false
                        message = "Локальные данные очищены"
                    }
                ) {
                    Text("Очистить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("Отмена") }
            }
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun LinkRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
private fun SectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
        modifier = Modifier.padding(start = 4.dp, top = 2.dp)
    )
}

@Composable
private fun SettingsRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold
        )
    }
}

private fun serverHost(): String = runCatching {
    java.net.URI(BuildConfig.SUPABASE_URL).host
}.getOrNull() ?: "не настроен"
