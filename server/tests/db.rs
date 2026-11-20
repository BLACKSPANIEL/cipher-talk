//! Проверка миграций на реальной PostgreSQL.
//!
//! Тест не пропускает ошибки молча: если `DATABASE_URL` задан, всё обязано
//! пройти; если не задан — тест помечает себя пропущенным через `eprintln`
//! (CI всегда задаёт `DATABASE_URL`, локально он приходит из `env.ps1`).

use cipher_server::db;

#[tokio::test]
async fn migrations_are_applied_once_and_schema_meta_is_present() {
    let Ok(url) = std::env::var("DATABASE_URL") else {
        eprintln!("skip: DATABASE_URL is not set");
        return;
    };

    let pool = sqlx::postgres::PgPoolOptions::new()
        .max_connections(2)
        .connect(&url)
        .await
        .expect("connect to database");

    // Первое применение.
    sqlx::migrate!("./migrations")
        .run(&pool)
        .await
        .expect("migrations must apply");

    let version = db::meta_value(&pool, "protocol_version")
        .await
        .expect("query schema_meta");
    assert_eq!(version.as_deref(), Some("1"), "protocol_version must be 1");

    let stage = db::meta_value(&pool, "schema_stage")
        .await
        .expect("query schema_meta");
    assert_eq!(
        stage.as_deref(),
        Some("0"),
        "schema_stage must be 0 after stage 0"
    );

    // Повторное применение — no-op, а не ошибка.
    sqlx::migrate!("./migrations")
        .run(&pool)
        .await
        .expect("second migration run must be a no-op");

    let applied: (i64,) = sqlx::query_as("SELECT count(*) FROM _sqlx_migrations")
        .fetch_one(&pool)
        .await
        .expect("count migrations");
    assert_eq!(applied.0, 1, "ровно одна миграция на этапе 0");

    // Расширения, на которые опирается схема.
    for extension in ["citext", "pgcrypto"] {
        let row: Option<(String,)> =
            sqlx::query_as("SELECT extname FROM pg_extension WHERE extname = $1")
                .bind(extension)
                .fetch_optional(&pool)
                .await
                .expect("extension query");
        assert!(row.is_some(), "extension {extension} must be installed");
    }

    pool.close().await;
}

#[tokio::test]
async fn readiness_ping_succeeds_on_real_database() {
    let Ok(url) = std::env::var("DATABASE_URL") else {
        eprintln!("skip: DATABASE_URL is not set");
        return;
    };

    let pool = sqlx::postgres::PgPoolOptions::new()
        .max_connections(1)
        .connect(&url)
        .await
        .expect("connect to database");

    db::ping(&pool).await.expect("SELECT 1 must succeed");
    pool.close().await;
}
