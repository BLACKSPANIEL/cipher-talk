# Cipher Talk — dev commands. Requires `just`: https://github.com/casey/just
set shell := ["pwsh", "-NoProfile", "-Command"]

# List commands
default:
    @just --list

# Build the Rust workspace
build:
    cargo build --workspace

# Run all Rust tests
test:
    cargo test --workspace --all-features

# Fast type check
check:
    cargo check --workspace --all-targets

# Format
fmt:
    cargo fmt --all

# Format check (CI)
fmt-check:
    cargo fmt --all -- --check

# Lint (CI)
lint:
    cargo clippy --workspace --all-targets --all-features -- -D warnings

# Dependency advisories, licenses, sources
deny:
    cargo deny check

# Start the local Supabase stack (requires Docker)
supabase-up:
    supabase start

# Stop the local Supabase stack
supabase-down:
    supabase stop

# Reset the local database and apply all migrations + seed
db-reset:
    supabase db reset

# Apply migrations to a linked project
db-push:
    supabase db push

# Run pgTAP database tests
db-test:
    supabase test db

# Lint SQL migrations and policies
db-lint:
    supabase db lint --level warning

# Serve Edge Functions locally
functions-serve:
    supabase functions serve

# Build the marketing site
site-build:
    npm --prefix apps/site run build

# Full local verification before commit
verify: fmt-check lint test db-lint
