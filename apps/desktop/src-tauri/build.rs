use std::path::PathBuf;

/// Читает apps/desktop/.env и встраивает публичные ключи в бинарник.
///
/// `option_env!` в supabase.rs видит только переменные процесса сборки.
/// Vite/Tauri не экспортируют .env в окружение Rust, поэтому без этого
/// шага собранный EXE требовал .env рядом с собой. Ключи публичные
/// (publishable/anon), доступ к данным ограничен RLS.
fn embed_env_file() {
    let manifest_dir = PathBuf::from(
        std::env::var("CARGO_MANIFEST_DIR").unwrap_or_else(|_| ".".to_string()),
    );
    let env_path = manifest_dir.join("../.env");

    // Пересобирать бинарник при изменении .env.
    println!("cargo:rerun-if-changed={}", env_path.display());

    let Ok(contents) = std::fs::read_to_string(&env_path) else {
        return;
    };

    for line in contents.lines() {
        let line = line.trim();

        if line.is_empty() || line.starts_with('#') {
            continue;
        }

        let Some((key, value)) = line.split_once('=') else {
            continue;
        };

        let key = key.trim();
        if key != "SUPABASE_URL" && key != "SUPABASE_ANON_KEY" {
            continue;
        }

        // Переменная окружения имеет приоритет над файлом.
        if std::env::var(key).is_ok() {
            continue;
        }

        let value = value.trim().trim_matches('"').trim_matches('\'');
        if !value.is_empty() {
            println!("cargo:rustc-env={key}={value}");
        }
    }
}

fn main() {
    println!("cargo:rerun-if-env-changed=SUPABASE_URL");
    println!("cargo:rerun-if-env-changed=SUPABASE_ANON_KEY");
    embed_env_file();
    tauri_build::build()
}
