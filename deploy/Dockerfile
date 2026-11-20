# syntax=docker/dockerfile:1

# ---- build ----
FROM rust:1.100-slim-bookworm AS builder

RUN apt-get update \
    && apt-get install -y --no-install-recommends pkg-config \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app

# Сначала манифесты: слой с зависимостями кэшируется между сборками.
COPY Cargo.toml Cargo.lock ./
COPY crates/cipher-proto/Cargo.toml crates/cipher-proto/
COPY crates/cipher-core/Cargo.toml crates/cipher-core/
COPY server/Cargo.toml server/

# Заглушки, чтобы `cargo fetch` отработал без исходников.
RUN mkdir -p crates/cipher-proto/src crates/cipher-core/src server/src \
    && echo '' > crates/cipher-proto/src/lib.rs \
    && echo '' > crates/cipher-core/src/lib.rs \
    && echo 'fn main() {}' > server/src/main.rs \
    && echo '' > server/src/lib.rs \
    && cargo fetch --locked

COPY crates ./crates
COPY server ./server
COPY rust-toolchain.toml rustfmt.toml ./

RUN cargo build --release -p cipher-server --locked

# ---- runtime ----
FROM debian:bookworm-slim AS runtime

RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates curl \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --system --uid 10001 --create-home cipher

COPY --from=builder /app/target/release/cipher-server /usr/local/bin/cipher-server

USER cipher
EXPOSE 8080

ENV CIPHER__SERVER__BIND=0.0.0.0:8080 \
    CIPHER__LOG__FORMAT=json \
    CIPHER__ENV=prod

HEALTHCHECK --interval=10s --timeout=3s --start-period=10s --retries=3 \
    CMD curl -fsS http://127.0.0.1:8080/health || exit 1

ENTRYPOINT ["/usr/local/bin/cipher-server"]
