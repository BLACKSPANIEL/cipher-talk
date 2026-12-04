# Правила ProGuard для release-сборки.
# kotlinx.serialization и supabase-kt содержат собственные consumer rules,
# поэтому здесь оставляем только модели приложения.

-keep class com.ciphertalk.app.domain.models.** { *; }
-keepattributes *Annotation*, InnerClasses
