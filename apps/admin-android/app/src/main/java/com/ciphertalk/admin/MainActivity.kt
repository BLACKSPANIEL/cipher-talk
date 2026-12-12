package com.ciphertalk.admin

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ciphertalk.admin.domain.models.AdminCapabilities
import com.ciphertalk.admin.ui.DashboardScreen
import com.ciphertalk.admin.ui.LoginScreen
import com.ciphertalk.admin.ui.common.friendlyError
import com.ciphertalk.admin.ui.theme.AdminBackground
import com.ciphertalk.admin.ui.theme.CipherAdminTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val app = AdminApp.from(this)
        if (app.bootstrapError != null) {
            setContent {
                CipherAdminTheme { BootstrapErrorScreen(app.bootstrapError!!) }
            }
            return
        }

        setContent {
            CipherAdminTheme { AdminRoot(app) }
        }
    }
}

/** Состояния корневого экрана: проверка сессии → вход → панель. */
private sealed interface RootState {
    data object Loading : RootState
    data class Login(val message: String? = null) : RootState
    data class Dashboard(val capabilities: AdminCapabilities) : RootState
}

@Composable
private fun AdminRoot(app: AdminApp) {
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<RootState>(RootState.Loading) }

    fun checkSession(message: String? = null) {
        scope.launch {
            state = RootState.Loading
            app.authRepository.awaitInitialization()

            if (!app.authRepository.isSignedIn()) {
                state = RootState.Login(message)
                return@launch
            }

            app.adminRepository.capabilities().fold(
                onSuccess = { caps ->
                    if (caps.isStaff) {
                        state = RootState.Dashboard(caps)
                    } else {
                        // Роль из профиля не используется: доступ решает
                        // серверная матрица прав.
                        app.authRepository.signOut()
                        state = RootState.Login("Раздел доступен только команде Cipher Talk.")
                    }
                },
                onFailure = { error ->
                    app.authRepository.signOut()
                    state = RootState.Login(
                        friendlyError(error, "Не удалось проверить права доступа")
                    )
                }
            )
        }
    }

    LaunchedEffect(Unit) { checkSession() }

    when (val current = state) {
        RootState.Loading -> SplashScreen()

        is RootState.Login -> LoginScreen(
            initialMessage = current.message,
            onSignedIn = { checkSession() }
        )

        is RootState.Dashboard -> DashboardScreen(
            app = app,
            capabilities = current.capabilities,
            onSignOut = {
                scope.launch {
                    app.authRepository.signOut()
                    state = RootState.Login("Вы вышли из аккаунта.")
                }
            }
        )
    }
}

@Composable
private fun SplashScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AdminBackground),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun BootstrapErrorScreen(message: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AdminBackground)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Cipher Admin",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
