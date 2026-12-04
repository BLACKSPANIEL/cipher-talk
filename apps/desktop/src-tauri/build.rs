fn main() {
    // Встроенные ключи пересобираются при изменении переменных окружения.
    println!("cargo:rerun-if-env-changed=SUPABASE_URL");
    println!("cargo:rerun-if-env-changed=SUPABASE_ANON_KEY");
    tauri_build::build()
}
