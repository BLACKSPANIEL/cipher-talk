package com.ciphertalk.app.ui.auth

import com.ciphertalk.app.ui.common.LocalizedActivity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.ciphertalk.app.CipherTalkApp
import com.ciphertalk.app.domain.USERNAME_REGEX
import com.ciphertalk.app.domain.normalizeUsername
import com.ciphertalk.app.ui.chat.ChatListActivity
import com.ciphertalk.app.ui.common.friendlyError
import com.ciphertalk.app.ui.theme.CipherTalkTheme
import kotlinx.coroutines.launch

private val EMAIL_REGEX = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

/** Регистрация: имя, username, email и пароль. */
class RegisterActivity : LocalizedActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            CipherTalkTheme {
                RegisterScreen(
                    onRegistered = {
                        startActivity(Intent(this, ChatListActivity::class.java))
                        finishAffinity()
                    },
                    onBack = { finish() }
                )
            }
        }
    }
}

@Composable
private fun RegisterScreen(
    onRegistered: () -> Unit,
    onBack: () -> Unit
) {
    val app = LocalContext.current.applicationContext as CipherTalkApp
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var displayName by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var accepted by rememberSaveable { mutableStateOf(false) }
    var newsletter by rememberSaveable { mutableStateOf(true) }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var resending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }

    val openUrl: (String) -> Unit = { url ->
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    val submit: () -> Unit = {
        val name = normalizeUsername(username)

        when {
            !USERNAME_REGEX.matches(name) ->
                error = "Username: 3–32 символа, только a-z, 0-9 и _"
            !EMAIL_REGEX.matches(email.trim()) -> error = "Похоже, email указан неверно"
            password.length < 8 ->
                error = "Пароль должен быть не короче 8 символов"
            password != confirm -> error = "Пароли не совпадают"
            !accepted -> error = "Подтвердите согласие с условиями"
            else -> {
                error = null
                info = null
                loading = true
                scope.launch {
                    // Supabase Auth не проверяет уникальность username,
                    // поэтому проверяем её до создания auth-пользователя.
                    // RPC доступна без входа и не упирается в RLS. Если
                    // сервер ещё не знает функцию, не блокируем регистрацию:
                    // триггер и ensureProfile подберут свободное имя.
                    val available = app.profileRepository.usernameAvailable(name)
                    if (available.getOrNull() == false) {
                        error = "Этот username уже занят"
                        loading = false
                        return@launch
                    }

                    app.authRepository.signUp(
                        email = email,
                        password = password,
                        username = name,
                        displayName = displayName.ifBlank { name },
                        newsletter = newsletter
                    )
                        .onSuccess { active ->
                            if (active) {
                                onRegistered()
                            } else {
                                info = "Аккаунт создан. Подтвердите email по ссылке " +
                                    "из письма, затем войдите."
                            }
                        }
                        .onFailure {
                            error = friendlyError(it, "Не удалось зарегистрироваться")
                        }
                    loading = false
                }
            }
        }
    }

    AuthScaffold(
        title = "Создать аккаунт",
        subtitle = "Один аккаунт для Android и Desktop"
    ) {
        OutlinedTextField(
            value = displayName,
            onValueChange = { displayName = it.take(64) },
            label = { Text("Как вас показывать") },
            supportingText = { Text("Необязательно. По умолчанию — username") },
            singleLine = true,
            enabled = !loading,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("Username") },
            supportingText = { Text("Латиница, цифры и _, от 3 до 32 символов") },
            singleLine = true,
            enabled = !loading,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth()
        )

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
            supportingText = { Text("Не короче 8 символов") },
            singleLine = true,
            enabled = !loading,
            shape = RoundedCornerShape(14.dp),
            visualTransformation = if (showPassword) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            trailingIcon = {
                TextButton(
                    onClick = { showPassword = !showPassword },
                    enabled = !loading
                ) {
                    Text(
                        text = if (showPassword) "Скрыть" else "Показать",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Next
            ),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = confirm,
            onValueChange = { confirm = it },
            label = { Text("Повторите пароль") },
            singleLine = true,
            enabled = !loading,
            shape = RoundedCornerShape(14.dp),
            visualTransformation = if (showPassword) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = accepted,
                onCheckedChange = { accepted = it },
                enabled = !loading
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = "Принимаю условия использования",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = newsletter,
                onCheckedChange = { newsletter = it },
                enabled = !loading
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = "Присылать новости проекта и обновления на email",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = { openUrl("https://cipher-talk-sigma.vercel.app/legal/terms/") },
                enabled = !loading
            ) {
                Text("Условия", style = MaterialTheme.typography.labelMedium)
            }
            TextButton(
                onClick = { openUrl("https://cipher-talk-sigma.vercel.app/legal/privacy/") },
                enabled = !loading
            ) {
                Text("Конфиденциальность", style = MaterialTheme.typography.labelMedium)
            }
        }

        error?.let {
            Text(
                text = it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }

        info?.let {
            Text(
                text = it,
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodySmall
            )

            TextButton(
                enabled = !resending && email.isNotBlank(),
                onClick = {
                    resending = true
                    error = null
                    scope.launch {
                        app.authRepository.resendConfirmation(email)
                            .onSuccess { info = "Письмо отправлено повторно. Проверьте почту." }
                            .onFailure {
                                error = friendlyError(it, "Не удалось отправить письмо")
                            }
                        resending = false
                    }
                }
            ) {
                Text(if (resending) "Отправляем…" else "Отправить письмо ещё раз")
            }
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
                    modifier = Modifier.height(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Text("Зарегистрироваться", fontWeight = FontWeight.SemiBold)
            }
        }

        TextButton(onClick = onBack, enabled = !loading) {
            Text("Уже есть аккаунт? Войти")
        }
    }
}
