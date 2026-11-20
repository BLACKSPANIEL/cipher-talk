#!/usr/bin/env python3
"""Static checks for the Cipher Talk repository.

Validates what tends to break silently:
  * Supabase config.toml parses and keeps the agreed invariants;
  * every table in the migrations has RLS enabled;
  * the CI workflow parses and contains the required jobs;
  * the forbidden self-hosted stack is gone;
  * JSON files parse;
  * .env.example documents every required variable.

Run:
    python tools/validate-configs.py
    python tools/validate-configs.py --strict   # warnings are errors

Exit code 0 — ok, 1 — errors.
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path

try:
    import tomllib
except ImportError:  # pragma: no cover
    print("ERROR: Python 3.11+ is required (tomllib)", file=sys.stderr)
    raise SystemExit(1)

try:
    import yaml
except ImportError:  # pragma: no cover
    print("ERROR: pyyaml is required (pip install pyyaml)", file=sys.stderr)
    raise SystemExit(1)

ROOT = Path(__file__).resolve().parent.parent
CONFIG = ROOT / "supabase" / "config.toml"
MIGRATIONS = ROOT / "supabase" / "migrations"
WORKFLOW = ROOT / ".github" / "workflows" / "ci.yml"
ENV_EXAMPLE = ROOT / ".env.example"
FORBIDDEN = [
    ROOT / "server",
    ROOT / "deploy" / "docker-compose.yml",
    ROOT / "deploy" / "Dockerfile",
]
REQUIRED_ENV = {
    "SUPABASE_URL",
    "SUPABASE_ANON_KEY",
    "SUPABASE_SERVICE_ROLE_KEY",
    "SUPABASE_JWT_SECRET",
}

errors: list[str] = []
warnings: list[str] = []


def err(message: str) -> None:
    errors.append(message)


def warn(message: str) -> None:
    warnings.append(message)


def check_supabase_config() -> None:
    if not CONFIG.exists():
        err("supabase/config.toml is missing")
        return
    try:
        data = tomllib.loads(CONFIG.read_text(encoding="utf-8"))
    except tomllib.TOMLDecodeError as exc:
        err(f"supabase/config.toml: invalid TOML: {exc}")
        return

    for section in ("api", "db", "auth", "storage", "realtime", "edge_runtime"):
        if section not in data:
            err(f"supabase/config.toml: missing [{section}]")

    if not data.get("project_id"):
        err("supabase/config.toml: project_id is required")

    auth = data.get("auth") or {}
    if auth.get("enable_anonymous_sign_ins") is not False:
        err("supabase/config.toml: guest mode must not use Supabase anonymous sign-ins")

    storage = data.get("storage") or {}
    limit = str(storage.get("file_size_limit", ""))
    if limit != "50MiB":
        err("supabase/config.toml: storage.file_size_limit must stay 50MiB on Free")

    functions = data.get("functions") or {}
    guest = functions.get("guest-session") or {}
    if guest.get("verify_jwt") is not False:
        err("supabase/config.toml: guest-session must run with verify_jwt = false")


def check_migrations() -> None:
    if not MIGRATIONS.exists():
        err("supabase/migrations is missing")
        return
    files = sorted(MIGRATIONS.glob("*.sql"))
    if not files:
        err("supabase/migrations has no SQL files")
        return

    text = "\n".join(path.read_text(encoding="utf-8") for path in files)
    tables = set(re.findall(r"create table public\.([a-z_]+)", text, re.IGNORECASE))
    if not tables:
        err("no public tables found in migrations")
        return

    for table in sorted(tables):
        pattern = rf"alter table public\.{table}\s+enable row level security"
        if not re.search(pattern, text, re.IGNORECASE):
            err(f"table public.{table} has no RLS enabled")

    if "create policy" not in text.lower():
        err("no RLS policies found in migrations")

    if "security definer" in text.lower() and "set search_path = ''" not in text:
        warn("security definer functions should pin an empty search_path")


def check_workflow() -> None:
    if not WORKFLOW.exists():
        err(".github/workflows/ci.yml is missing")
        return
    try:
        data = yaml.safe_load(WORKFLOW.read_text(encoding="utf-8"))
    except yaml.YAMLError as exc:
        err(f"ci.yml: invalid YAML: {exc}")
        return
    jobs = data.get("jobs") or {}
    for required in ("rust", "supabase", "configs"):
        if required not in jobs:
            err(f"ci.yml: missing job `{required}`")

    rust = json.dumps(jobs.get("rust", {}))
    for needle in ("cargo fmt", "cargo clippy", "cargo test"):
        if needle not in rust:
            err(f"ci.yml: rust job is missing `{needle}`")

    supabase = json.dumps(jobs.get("supabase", {}))
    for needle in ("supabase db reset", "supabase test db", "supabase db lint"):
        if needle not in supabase:
            err(f"ci.yml: supabase job is missing `{needle}`")


def check_forbidden_stack() -> None:
    for path in FORBIDDEN:
        if path.exists():
            err(f"forbidden self-hosted artifact present: {path.relative_to(ROOT)}")
    readme = (ROOT / "README.md").read_text(encoding="utf-8").lower()
    if "docker-compose" in readme or "docker compose" in readme:
        warn("README mentions docker-compose; the target stack is Supabase-only")


def check_json() -> None:
    for path in ROOT.rglob("*.json"):
        if any(part in {".git", "node_modules", "target", ".gradle"} for part in path.parts):
            continue
        try:
            json.loads(path.read_text(encoding="utf-8"))
        except json.JSONDecodeError as exc:
            err(f"{path.relative_to(ROOT)}: invalid JSON: {exc}")


def check_adr_index() -> None:
    adr_dir = ROOT / "docs" / "adr"
    index = adr_dir / "README.md"
    if not index.exists():
        err("docs/adr/README.md is missing")
        return
    text = index.read_text(encoding="utf-8")
    files = sorted(path.name for path in adr_dir.glob("*.md") if path.name != "README.md")
    if not files:
        err("docs/adr has no ADR files")
        return
    for name in files:
        if name not in text:
            err(f"docs/adr/README.md does not list {name}")


def check_env_example() -> None:
    if not ENV_EXAMPLE.exists():
        err(".env.example is missing")
        return
    keys = set()
    for line in ENV_EXAMPLE.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        keys.add(line.split("=", 1)[0].strip())
    missing = REQUIRED_ENV - keys
    if missing:
        err(f".env.example is missing: {', '.join(sorted(missing))}")


def main() -> int:
    parser = argparse.ArgumentParser(description="Validate Cipher Talk configuration")
    parser.add_argument("--strict", action="store_true", help="treat warnings as errors")
    args = parser.parse_args()

    check_supabase_config()
    check_migrations()
    check_workflow()
    check_forbidden_stack()
    check_json()
    check_adr_index()
    check_env_example()

    for message in warnings:
        print(f"WARN  {message}")
    for message in errors:
        print(f"ERROR {message}")

    if args.strict and warnings:
        errors.extend(f"(strict) {w}" for w in warnings)

    if errors:
        print(f"\nfailed: {len(errors)} errors, {len(warnings)} warnings")
        return 1

    print(f"ok: 0 errors, {len(warnings)} warnings")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
