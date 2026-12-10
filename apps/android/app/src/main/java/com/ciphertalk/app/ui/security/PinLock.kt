package com.ciphertalk.app.ui.security

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.ciphertalk.app.ui.theme.BrandGradient
import com.ciphertalk.app.ui.theme.CipherLine
import com.ciphertalk.app.ui.theme.CipherTalkTheme
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * PIN-код приложения.
 *
 * Хранится только соль и SHA-256 от соли с PIN в EncryptedSharedPreferences.
 * Сам PIN на диск не попадает.
 */
object PinLockStore {
    private const val PREFS = "cipher_pin_lock"
    private const val ENABLED = "enabled"
    private const val SALT = "salt"
    private const val HASH = "hash"

    @Volatile
    private var cached: SharedPreferences? = null

    private fun prefs(context: Context): SharedPreferences =
        cached ?: synchronized(this) {
            cached ?: runCatching {
                val masterKey = MasterKey.Builder(context.applicationContext)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                EncryptedSharedPreferences.create(
                    context.applicationContext,
                    PREFS,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
            }.getOrElse {
                // Крайний случай: Keystore недоступен. PIN всё равно работает,
                // но хранится в обычных prefs — лучше, чем падение приложения.
                context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            }.also { cached = it }
        }

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(ENABLED, false)

    fun setPin(context: Context, pin: String) {
        require(pin.length == 4 && pin.all(Char::isDigit)) { "PIN должен состоять из 4 цифр" }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val saltText = Base64.encodeToString(salt, Base64.NO_WRAP)
        val hash = hash(saltText, pin)
        prefs(context).edit()
            .putBoolean(ENABLED, true)
            .putString(SALT, saltText)
            .putString(HASH, hash)
            .apply()
    }

    fun verify(context: Context, pin: String): Boolean {
        val store = prefs(context)
        if (!store.getBoolean(ENABLED, false)) return true
        val salt = store.getString(SALT, null) ?: return false
        val expected = store.getString(HASH, null) ?: return false
        return MessageDigest.isEqual(
            hash(salt, pin).toByteArray(),
            expected.toByteArray()
        )
    }

    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
    }

    private fun hash(salt: String, pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$salt:$pin".toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(digest, Base64.NO_WRAP)
    }
}

/**
 * Глобальное состояние блокировки.
 *
 * Пока приложение на переднем плане, переходы между экранами не блокируются.
 * Как только все activity уходят в фон, [CipherTalkApp] ставит locked = true,
 * и при возврате любой экран показывает PIN.
 */
object PinLockState {
    @Volatile
    var locked: Boolean = false
}

/**
 * Оборачивает экран блокировкой. Используется на всех основных экранах,
 * чтобы PIN спрашивался и в списке чатов, и внутри переписки.
 */
@Composable
fun PinLockGate(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var enabled by remember { mutableStateOf(PinLockStore.isEnabled(context)) }
    var locked by remember { mutableStateOf(enabled && PinLockState.locked) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                enabled = PinLockStore.isEnabled(context)
                locked = enabled && PinLockState.locked
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        content()
        if (enabled && locked) {
            PinLockScreen(
                onUnlocked = {
                    PinLockState.locked = false
                    locked = false
                }
            )
        }
    }
}

@Composable
private fun PinLockScreen(onUnlocked: () -> Unit) {
    val context = LocalContext.current
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val activity = context as? FragmentActivity
    val biometricAvailable = remember {
        activity != null && BiometricManager.from(context)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }

    fun submit(value: String) {
        if (PinLockStore.verify(context, value)) {
            error = null
            pin = ""
            onUnlocked()
        } else {
            error = "Неверный PIN"
            pin = ""
        }
    }

    fun openBiometric() {
        val host = activity ?: return
        val prompt = BiometricPrompt(
            host,
            ContextCompat.getMainExecutor(host),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult
                ) {
                    onUnlocked()
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Разблокировать Cipher Talk")
            .setSubtitle("Подтвердите личность")
            .setNegativeButtonText("Использовать PIN")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .build()
        prompt.authenticate(info)
    }

    LaunchedEffect(biometricAvailable) {
        // Сразу предлагаем биометрию, если она настроена.
        if (biometricAvailable) runCatching { openBiometric() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF06100C),
                        MaterialTheme.colorScheme.background,
                        Color(0xFF081018)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            border = androidx.compose.foundation.BorderStroke(1.dp, CipherLine),
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Brush.linearGradient(BrandGradient)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "C",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFF052015)
                    )
                }

                Spacer(Modifier.height(16.dp))

                Text(
                    text = "Cipher Talk заблокирован",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(Modifier.height(6.dp))

                Text(
                    text = "Введите PIN-код, чтобы продолжить",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(22.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    repeat(4) { index ->
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(
                                    if (index < pin.length) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        CipherLine
                                    }
                                )
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                Text(
                    text = error.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.height(18.dp)
                )

                Spacer(Modifier.height(6.dp))

                val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9")
                keys.chunked(3).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        row.forEach { key ->
                            PinKey(
                                label = key,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (pin.length < 4) {
                                        val next = pin + key
                                        pin = next
                                        error = null
                                        if (next.length == 4) submit(next)
                                    }
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (biometricAvailable) {
                            PinKey(
                                label = "Биометрия",
                                icon = true,
                                onClick = ::openBiometric
                            )
                        }
                    }
                    PinKey(
                        label = "0",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (pin.length < 4) {
                                val next = pin + "0"
                                pin = next
                                error = null
                                if (next.length == 4) submit(next)
                            }
                        }
                    )
                    PinKey(
                        label = "Стереть",
                        backspace = true,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            pin = pin.dropLast(1)
                            error = null
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PinKey(
    label: String,
    modifier: Modifier = Modifier,
    icon: Boolean = false,
    backspace: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        border = androidx.compose.foundation.BorderStroke(1.dp, CipherLine),
        modifier = modifier
            .height(56.dp)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            when {
                icon -> Icon(
                    Icons.Default.Fingerprint,
                    contentDescription = label,
                    tint = MaterialTheme.colorScheme.primary
                )

                backspace -> Icon(
                    Icons.Default.Backspace,
                    contentDescription = label,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )

                else -> Text(
                    text = label,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

/** Небольшой помощник для экранов, где PIN-код ещё не включён. */
@Composable
fun ensurePinTheme(content: @Composable () -> Unit) {
    CipherTalkTheme(content = content)
}
