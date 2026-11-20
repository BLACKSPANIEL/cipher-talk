#!/usr/bin/env python3
"""Проверка конфигурации Cipher Talk без Docker и без GitHub.

Проверяет то, что обычно ломается молча:
  * синтаксис YAML (compose, workflow);
  * инварианты docker-compose: healthcheck у stateful-сервисов, условия
    depends_on, отсутствие секретов в открытом виде, нет устаревшего `version:`;
  * инварианты workflow: обязательные джобы и шаги на месте;
  * Dockerfile: многостадийная сборка, запуск не от root, HEALTHCHECK;
  * если установлен `jsonschema` — валидирует compose против официальной схемы
    compose-spec (файл кэшируется в tools/.cache).

Запуск:
    python tools/validate-configs.py
    python tools/validate-configs.py --strict   # предупреждения = ошибка

Код возврата 0 — всё хорошо, 1 — есть ошибки.
"""

from __future__ import annotations

import argparse
import json
import re
import sys
import urllib.request
from pathlib import Path

try:
    import yaml
except ImportError:  # pragma: no cover
    print("ERROR: нужен pyyaml (pip install pyyaml)", file=sys.stderr)
    raise SystemExit(1)

ROOT = Path(__file__).resolve().parent.parent
COMPOSE = ROOT / "deploy" / "docker-compose.yml"
WORKFLOW = ROOT / ".github" / "workflows" / "ci.yml"
DOCKERFILE = ROOT / "deploy" / "Dockerfile"
COMPOSE_SCHEMA_URL = (
    "https://raw.githubusercontent.com/compose-spec/compose-spec/main/schema/compose-spec.json"
)
CACHE = ROOT / "tools" / ".cache" / "compose-spec.json"

errors: list[str] = []
warnings: list[str] = []


def err(msg: str) -> None:
    errors.append(msg)


def warn(msg: str) -> None:
    warnings.append(msg)


def load_yaml(path: Path) -> dict:
    if not path.exists():
        err(f"нет файла {path.relative_to(ROOT)}")
        return {}
    try:
        data = yaml.safe_load(path.read_text(encoding="utf-8"))
    except yaml.YAMLError as exc:
        err(f"{path.relative_to(ROOT)}: невалидный YAML: {exc}")
        return {}
    if not isinstance(data, dict):
        err(f"{path.relative_to(ROOT)}: ожидался YAML-объект верхнего уровня")
        return {}
    return data


def check_compose(compose: dict) -> None:
    rel = COMPOSE.relative_to(ROOT)
    if not compose:
        return

    if "version" in compose:
        err(f"{rel}: устаревший ключ `version` (Compose Specification его не использует)")

    services = compose.get("services") or {}
    if not isinstance(services, dict) or not services:
        err(f"{rel}: нет секции services")
        return

    expected = {"postgres", "redis", "server"}
    missing = expected - set(services)
    if missing:
        err(f"{rel}: отсутствуют сервисы {sorted(missing)}")

    for name, svc in services.items():
        if not isinstance(svc, dict):
            err(f"{rel}: сервис {name} должен быть объектом")
            continue
        if "restart" not in svc:
            warn(f"{rel}: у сервиса {name} нет restart")
        # Долгоживущие stateful-сервисы обязаны иметь healthcheck.
        if name in {"postgres", "redis", "server"} and "healthcheck" not in svc:
            err(f"{rel}: у {name} нет healthcheck")

    # depends_on должен ждать здоровья, а не просто старта.
    server = services.get("server") or {}
    depends = server.get("depends_on") or {}
    if not isinstance(depends, dict):
        err(f"{rel}: server.depends_on должен быть в длинной форме с condition")
    else:
        for dep, conf in depends.items():
            if not isinstance(conf, dict) or conf.get("condition") != "service_healthy":
                err(f"{rel}: server зависит от {dep} без condition: service_healthy")

    # Секреты не должны быть литералами: допустимы только ${VAR...} / ${VAR:-default}.
    secret_re = re.compile(r"(password|secret|token|key)=", re.IGNORECASE)
    for name, svc in services.items():
        for item in svc.get("environment") or []:
            if not isinstance(item, str) or not secret_re.search(item):
                continue
            value = item.split("=", 1)[1] if "=" in item else ""
            if value and not value.startswith("${"):
                err(f"{rel}: {name}.{item.split('=')[0]} задан литералом, нужен ${{VAR}}")

    # Порт наружу у БД в продакшене — предупреждение.
    for db in ("postgres", "redis"):
        if db in services and (services[db].get("ports") or []):
            warn(f"{rel}: {db} публикует порт наружу (нормально для dev, уберите в prod)")

    # Все тома, на которые ссылаются сервисы, должны быть объявлены.
    declared = set((compose.get("volumes") or {}).keys())
    for name, svc in services.items():
        for vol in svc.get("volumes") or []:
            if isinstance(vol, str) and not vol.startswith((".", "/", "~", "$")):
                vol_name = vol.split(":", 1)[0]
                if vol_name not in declared:
                    err(f"{rel}: том {vol_name} не объявлен в volumes")


def check_workflow(workflow: dict) -> None:
    rel = WORKFLOW.relative_to(ROOT)
    if not workflow:
        return
    if "jobs" not in workflow:
        err(f"{rel}: нет секции jobs")
        return
    jobs = workflow["jobs"]
    for required in ("rust", "deny"):
        if required not in jobs:
            err(f"{rel}: нет джобы {required}")

    rust_steps = json.dumps(jobs.get("rust", {}), ensure_ascii=False)
    for needle in ("cargo fmt", "cargo clippy", "cargo test"):
        if needle not in rust_steps:
            err(f"{rel}: в джобе rust нет шага `{needle}`")

    # Отключённые/заглушечные шаги не должны тихо маскировать проверки.
    for job, body in jobs.items():
        for step in body.get("steps") or []:
            run = (step or {}).get("run") or ""
            if "|| true" in run and "timeout" not in run:
                warn(f"{rel}: {job}: шаг с `|| true` может скрывать ошибку")


def check_dockerfile() -> None:
    rel = DOCKERFILE.relative_to(ROOT)
    if not DOCKERFILE.exists():
        err(f"нет файла {rel}")
        return
    text = DOCKERFILE.read_text(encoding="utf-8")
    froms = re.findall(r"^FROM\s+\S+", text, re.MULTILINE)
    if len(froms) < 2:
        err(f"{rel}: ожидалась многостадийная сборка (FROM ... AS builder + runtime)")
    if not re.search(r"^USER\s+(?!root)\S+", text, re.MULTILINE):
        err(f"{rel}: контейнер запускается от root, нужен USER")
    if "HEALTHCHECK" not in text:
        err(f"{rel}: нет HEALTHCHECK")
    if "ENTRYPOINT" not in text:
        err(f"{rel}: нет ENTRYPOINT")
    if "--locked" not in text:
        warn(f"{rel}: сборка без --locked — версии зависимостей могут уехать")


def check_compose_schema(compose: dict) -> None:
    """Валидация против официальной JSON-схемы compose-spec (если есть jsonschema)."""
    try:
        import jsonschema
    except ImportError:
        warn("jsonschema не установлен: пропускаю проверку схемы compose-spec")
        return

    schema: dict | None = None
    if CACHE.exists():
        schema = json.loads(CACHE.read_text(encoding="utf-8"))
    else:
        try:
            with urllib.request.urlopen(COMPOSE_SCHEMA_URL, timeout=15) as resp:  # noqa: S310
                schema = json.loads(resp.read().decode("utf-8"))
            CACHE.parent.mkdir(parents=True, exist_ok=True)
            CACHE.write_text(json.dumps(schema), encoding="utf-8")
        except Exception as exc:  # noqa: BLE001
            warn(f"не удалось скачать схему compose-spec: {exc}")
            return

    validator = jsonschema.Draft7Validator(schema)
    for problem in sorted(validator.iter_errors(compose), key=lambda e: list(e.path)):
        location = ".".join(str(p) for p in problem.path) or "<root>"
        err(f"compose-spec: {location}: {problem.message}")


def check_monitoring() -> None:
    """Мониторинг: YAML/JSON валидны, ссылки на метрики и uid согласованы."""
    monitoring = ROOT / "deploy" / "monitoring"
    if not monitoring.exists():
        warn("нет deploy/monitoring — стек мониторинга не настроен")
        return

    prometheus = load_yaml(monitoring / "prometheus.yml")
    if prometheus:
        jobs = {j.get("job_name") for j in (prometheus.get("scrape_configs") or [])}
        if "cipher-server" not in jobs:
            err(f"{prometheus_path()}: нет job `cipher-server`")
        for job in prometheus.get("scrape_configs") or []:
            if job.get("job_name") == "cipher-server":
                if job.get("metrics_path") != "/metrics":
                    err(f"{prometheus_path()}: metrics_path должен быть /metrics")
                targets = (job.get("static_configs") or [{}])[0].get("targets") or []
                if not any(t.endswith(":9090") for t in targets):
                    err(f"{prometheus_path()}: target должен указывать на порт метрик 9090")

    alerts = load_yaml(monitoring / "alerts.yml")
    if alerts:
        allowed_prefixes = ("cipher_", "up", "sum", "histogram_quantile", "rate", "on", "and", "(")
        for group in alerts.get("groups") or []:
            for rule in group.get("rules") or []:
                expr = (rule.get("expr") or "").strip()
                if not expr:
                    err(f"alerts.yml: у правила {rule.get('alert')} пустой expr")
                    continue
                if "cipher_" not in expr and "up{" not in expr:
                    err(
                        f"alerts.yml: правило {rule.get('alert')} не использует "
                        f"метрики сервера: {expr[:40]}"
                    )
                if not rule.get("for"):
                    warn(f"alerts.yml: у правила {rule.get('alert')} нет `for` (мгновенные срабатывания)")
        del allowed_prefixes

    datasources_dir = monitoring / "grafana" / "provisioning" / "datasources"
    dashboard_file = monitoring / "grafana" / "dashboards" / "cipher-server.json"
    if datasources_dir.exists():
        uids = set()
        for path in datasources_dir.glob("*.yml"):
            data = load_yaml(path) or {}
            for ds in data.get("datasources") or []:
                uids.add(ds.get("uid"))
        if not uids:
            err("grafana: нет датасорсов в provisioning")
        if dashboard_file.exists():
            try:
                dashboard = json.loads(dashboard_file.read_text(encoding="utf-8"))
            except json.JSONDecodeError as exc:
                err(f"grafana/dashboards/cipher-server.json: невалидный JSON: {exc}")
                return
            refs = {
                panel.get("datasource", {}).get("uid")
                for panel in dashboard.get("panels") or []
                if isinstance(panel.get("datasource"), dict)
            }
            unknown = {u for u in refs if u not in uids}
            if unknown:
                err(f"grafana: дашборд ссылается на неизвестный uid {sorted(unknown)}")
            if not dashboard.get("uid"):
                err("grafana: у дашборда нет uid")


def prometheus_path() -> str:
    return "deploy/monitoring/prometheus.yml"


def main() -> int:
    parser = argparse.ArgumentParser(description="Проверка конфигов Cipher Talk")
    parser.add_argument("--strict", action="store_true", help="считать предупреждения ошибками")
    parser.add_argument("--no-schema", action="store_true", help="не проверять схему compose-spec")
    args = parser.parse_args()

    compose = load_yaml(COMPOSE)
    check_compose(compose)
    if not args.no_schema and compose:
        check_compose_schema(compose)

    check_workflow(load_yaml(WORKFLOW))
    check_dockerfile()
    check_monitoring()

    for message in warnings:
        print(f"WARN  {message}")
    for message in errors:
        print(f"ERROR {message}")

    if args.strict and warnings:
        errors.extend(f"(strict) {w}" for w in warnings)

    if errors:
        print(f"\nпровалено: {len(errors)} ошибок, {len(warnings)} предупреждений")
        return 1

    print(f"ок: 0 ошибок, {len(warnings)} предупреждений")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
