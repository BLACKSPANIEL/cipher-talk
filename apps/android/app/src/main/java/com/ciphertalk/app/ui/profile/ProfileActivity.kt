package com.ciphertalk.app.ui.profile

import com.ciphertalk.app.ui.common.LocalizedActivity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.ciphertalk.app.CipherTalkApp
import com.ciphertalk.app.domain.USERNAME_REGEX
import com.ciphertalk.app.domain.models.User
import com.ciphertalk.app.domain.normalizeUsername
import com.ciphertalk.app.ui.common.compressImageToWebp
import com.ciphertalk.app.ui.common.friendlyError
import com.ciphertalk.app.ui.security.PinLockGate
import com.ciphertalk.app.ui.theme.BrandGradient
import com.ciphertalk.app.ui.theme.CipherLine
import com.ciphertalk.app.ui.theme.CipherTalkTheme
import kotlinx.coroutines.launch

private val STATUS_OPTIONS = listOf(
    "online" to "Онлайн",
    "away" to "Отошёл",
    "offline" to "Не в сети"
)

/**
 * Профиль — только личные данные: аватар, имя, username и статус.
 * Остальные настройки живут в отдельном экране SettingsActivity.
 */
class ProfileActivity : LocalizedActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val peerId = intent.getStringExtra(EXTRA_USER_ID)
        setContent {
            CipherTalkTheme {
                PinLockGate {
                    if (peerId.isNullOrBlank()) {
                        ProfileScreen(onBack = { finish() })
                    } else {
                        PeerProfileScreen(userId = peerId, onBack = { finish() })
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_USER_ID = "user_id"
    }
}

/**
 * Профиль собеседника: только чтение. Аватар, имя, username и статус.
 * Нужен, чтобы открыть карточку из шапки чата и из списка чатов.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PeerProfileScreen(userId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as CipherTalkApp

    var peer by remember { mutableStateOf<User?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(userId) {
        app.profileRepository.getProfile(userId)
            .onSuccess { peer = it }
            .onFailure { error = friendlyError(it, "Не удалось загрузить профиль") }
        loading = false
    }

    val statusLabel = when (peer?.status) {
        "away" -> "Отошёл"
        "offline" -> "Не в сети"
        else -> "Онлайн"
    }
    val initial = (peer?.displayName?.firstOrNull() ?: peer?.username?.firstOrNull())
        ?.uppercase() ?: "?"

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                title = { Text("Профиль", fontWeight = FontWeight.SemiBold) },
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
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, CipherLine),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(104.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(BrandGradient)),
                        contentAlignment = Alignment.Center
                    ) {
                        val avatar = peer?.avatarUrl
                        if (!avatar.isNullOrBlank()) {
                            AsyncImage(
                                model = avatar,
                                contentDescription = "Аватар",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text(
                                text = initial,
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF052015)
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = peer?.displayName?.ifBlank { null } ?: "@${peer?.username.orEmpty()}",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "@${peer?.username.orEmpty()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Text(
                text = "Связь защищена TLS 1.3. Сквозное шифрование — в планах.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                modifier = Modifier.fillMaxWidth()
            )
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
    var status by remember { mutableStateOf("online") }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var uploading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun applyProfile(profile: User) {
        user = profile
        displayName = profile.displayName.orEmpty().ifBlank { profile.username.orEmpty() }
        username = profile.username.orEmpty()
        status = profile.status?.takeIf { value -> value in STATUS_OPTIONS.map { it.first } }
            ?: "online"
    }

    LaunchedEffect(Unit) {
        app.authRepository.ensureProfile()
            .onSuccess(::applyProfile)
            .onFailure { error = friendlyError(it, "Не удалось загрузить профиль") }
        loading = false
    }

    val pickAvatar = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        val current = user
        if (uri == null || current == null) return@rememberLauncherForActivityResult
        uploading = true
        error = null
        message = null
        scope.launch {
            val result = runCatching {
                val bytes = compressImageToWebp(
                    context = context,
                    uri = uri,
                    maxSide = 512,
                    maxBytes = 1024 * 1024
                ) ?: error("Не удалось подготовить изображение")
                app.storageRepository.uploadAvatar(current.id, bytes).getOrThrow()
            }
            result
                .onSuccess { url ->
                    val updated = current.copy(avatarUrl = url)
                    app.profileRepository.save(updated)
                        .onSuccess {
                            applyProfile(updated)
                            message = "Аватар обновлён"
                        }
                        .onFailure { error = friendlyError(it, "Не удалось сохранить аватар") }
                }
                .onFailure { error = friendlyError(it, "Не удалось загрузить аватар") }
            uploading = false
        }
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
                            applyProfile(next)
                            message = "Сохранено"
                        }
                        .onFailure { error = friendlyError(it, "Не удалось сохранить") }
                    saving = false
                }
            }
        }
    }

    val initial = (username.ifBlank { app.authRepository.currentEmail.orEmpty() })
        .firstOrNull()?.uppercase() ?: "?"

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                title = { Text("Профиль", fontWeight = FontWeight.SemiBold) },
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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, CipherLine),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(104.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(BrandGradient))
                            .clickable(enabled = !uploading) { pickAvatar.launch("image/*") },
                        contentAlignment = Alignment.Center
                    ) {
                        val avatar = user?.avatarUrl
                        if (!avatar.isNullOrBlank()) {
                            AsyncImage(
                                model = avatar,
                                contentDescription = "Аватар",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text(
                                text = initial,
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF052015)
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.45f),
                            modifier = Modifier.align(Alignment.BottomEnd).padding(2.dp)
                        ) {
                            Icon(
                                Icons.Default.PhotoCamera,
                                contentDescription = "Сменить аватар",
                                tint = Color.White,
                                modifier = Modifier.padding(6.dp).size(16.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = if (uploading) "Загружаем аватар…" else "@${username.ifBlank { "user" }}",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = app.authRepository.currentEmail.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            OutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it.take(64) },
                label = { Text("Отображаемое имя") },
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
                color = MaterialTheme.colorScheme.onSurfaceVariant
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
                Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
            }
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Button(
                onClick = save,
                enabled = !saving,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) {
                Text(if (saving) "Сохраняем…" else "Сохранить", fontWeight = FontWeight.SemiBold)
            }

            Text(
                text = "Связь защищена TLS 1.3. Сквозное шифрование — в планах.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
