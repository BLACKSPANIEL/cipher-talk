package com.ciphertalk.app.ui.auth

import com.ciphertalk.app.ui.common.LocalizedActivity
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ciphertalk.app.CipherTalkApp
import com.ciphertalk.app.R
import com.ciphertalk.app.domain.models.VersionCheck
import com.ciphertalk.app.ui.chat.ChatListActivity
import com.ciphertalk.app.ui.common.ConfigScreen
import com.ciphertalk.app.ui.common.friendlyError
import com.ciphertalk.app.ui.theme.CipherLine
import com.ciphertalk.app.ui.theme.CipherTalkTheme
import com.ciphertalk.app.ui.updates.CriticalUpdateOverlay
import com.ciphertalk.app.ui.updates.openUpdateUrl
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Вход. Если сессия уже есть в EncryptedSharedPreferences,
 * сразу открываем список чатов.
 */
class LoginActivity : LocalizedActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val app = CipherTalkApp.from(this)

        if (app.bootstrapError != null) {
            setContent {
                CipherTalkTheme { ConfigScreen(app.bootstrapError!!) }
            }
            return
        }

        setContent {
            CipherTalkTheme {
                var showLogin by remember { mutableStateOf(false) }
                var update by remember { mutableStateOf<VersionCheck?>(null) }
                val context = LocalContext.current

                LaunchedEffect(Unit) {
                    // supabase-kt читает сохранённую сессию асинхронно.
                    // Без ожидания вернувшийся пользователь увидит вход.
                    app.authRepository.awaitInitialization()
                    if (app.authRepository.isSignedIn()) {
                        openChats()
                    } else {
                        showLogin = true
                    }
                }

                // Проверка обновлений до входа: критическая версия не должна
                // пускать устаревший клиент даже на экран логина.
                LaunchedEffect(Unit) {
                    while (true) {
                        app.versionRepository.check().onSuccess { update = it }
                        delay(6L * 60L * 60L * 1000L)
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    if (showLogin) {
                        LoginScreen(
                            onLoggedIn = ::openChats,
                            onRegister = {
                                startActivity(
                                    Intent(this@LoginActivity, RegisterActivity::class.java)
                                )
                            }
                        )
                    } else {
                        SplashScreen()
                    }

                    update?.takeIf { it.isCritical }?.let { critical ->
                        CriticalUpdateOverlay(
                            update = critical,
                            onDownload = { openUpdateUrl(context, critical.downloadUrl) }
                        )
                    }
                }
            }
        }
    }

    private fun openChats() {
        startActivity(Intent(this, ChatListActivity::class.java))
        finish()
    }
}

@Composable
private fun LoginScreen(
    onLoggedIn: () -> Unit,
    onRegister: () -> Unit
) {
    val app = LocalContext.current.applicationContext as CipherTalkApp
    val scope = rememberCoroutineScope()

    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val submit: () -> Unit = {
        when {
            email.isBlank() || password.isBlank() -> error = "Заполните email и пароль"
            !email.contains("@") -> error = "Похоже, email указан неверно"
            password.length < 6 -> error = "Пароль должен быть не короче 6 символов"
            else -> {
                error = null
                loading = true
                scope.launch {
                    app.authRepository.signIn(email, password)
                        .onSuccess { onLoggedIn() }
                        .onFailure { error = friendlyError(it, "Не удалось войти") }
                    loading = false
                }
            }
        }
    }

    AuthScaffold(
        title = "С возвращением",
        subtitle = "Твои разговоры. Только твои."
    ) {
        OutlinedTextField(
            value = email,
            onValueChange = { email = it.trim() },
            label = { Text("Email") },
            singleLine = true,
            enabled = !loading,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next
            ),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Пароль") },
            singleLine = true,
            enabled = !loading,
            shape = RoundedCornerShape(14.dp),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.fillMaxWidth()
        )

        error?.let {
            Text(
                text = it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }

        Button(
            onClick = submit,
            enabled = !loading,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Text("Войти", fontWeight = FontWeight.SemiBold)
            }
        }

        TextButton(onClick = onRegister, enabled = !loading) {
            Text("Нет аккаунта? Создать")
        }
    }
}

/** Показывается, пока supabase-kt восстанавливает сессию. */
@Composable
private fun SplashScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
    }
}

/**
 * Общий каркас для экранов входа и регистрации: логотип, заголовок,
 * прокручиваемая форма и отступ под клавиатуру.
 */
@Composable
internal fun AuthScaffold(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF08130F),
                        MaterialTheme.colorScheme.background,
                        Color(0xFF081019)
                    )
                )
            )
    ) {
        // Мягкие декоративные окружности — глубина без тяжёлых ассетов.
        Box(
            modifier = Modifier
                .size(300.dp)
                .offset(x = (-90).dp, y = (-70).dp)
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                    CircleShape
                )
        )
        Box(
            modifier = Modifier
                .size(220.dp)
                .align(Alignment.TopEnd)
                .offset(x = 90.dp, y = (-40).dp)
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.tertiary.copy(alpha = 0.10f),
                    CircleShape
                )
        )
        Box(
            modifier = Modifier
                .size(180.dp)
                .align(Alignment.BottomStart)
                .offset(x = (-60).dp, y = 80.dp)
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.06f),
                    CircleShape
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Spacer(Modifier.height(14.dp))

            Image(
                painter = painterResource(R.drawable.ic_launcher),
                contentDescription = null,
                modifier = Modifier
                    .size(86.dp)
                    .shadow(20.dp, RoundedCornerShape(24.dp))
                    .clip(RoundedCornerShape(24.dp))
            )

            Text(
                text = "Cipher Talk",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )

            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )

            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(6.dp))

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, CipherLine),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 430.dp)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    content()
                }
            }

            Text(
                text = "MVP: сообщения хранятся на сервере. E2E-шифрование — следующий этап.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(22.dp))
        }
    }
}
