import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Ключи не хардкодим: берём из local.properties (не коммитится) или из env.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

fun secret(name: String): String =
    localProperties.getProperty(name) ?: System.getenv(name) ?: ""

android {
    namespace = "com.ciphertalk.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ciphertalk.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "1.4.0"

        buildConfigField("String", "SUPABASE_URL", "\"${secret("SUPABASE_URL")}\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"${secret("SUPABASE_ANON_KEY")}\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.01.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    implementation("androidx.fragment:fragment-ktx:1.8.5")

    // Шифрованное локальное хранилище сессии (EncryptedSharedPreferences).
    implementation("androidx.security:security-crypto:1.1.0")

    // PIN-код и разблокировка по отпечатку / лицу.
    implementation("androidx.biometric:biometric:1.1.0")

    // Загрузка аватарок в Supabase Storage и их отображение.
    implementation("io.github.jan-tennert.supabase:storage-kt:3.1.4")
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Генерация QR-кода для настройки TOTP.
    implementation("com.google.zxing:core:3.5.3")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.0")

    // Supabase: Auth, PostgREST и Realtime.
    implementation("io.github.jan-tennert.supabase:postgrest-kt:3.1.4")
    implementation("io.github.jan-tennert.supabase:auth-kt:3.1.4")
    implementation("io.github.jan-tennert.supabase:realtime-kt:3.1.4")
    implementation("io.ktor:ktor-client-okhttp:3.0.3")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
