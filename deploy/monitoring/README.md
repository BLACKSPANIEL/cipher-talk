# Мониторинг Cipher Talk

Заготовка стека наблюдаемости из ТЗ (`docs/00-spec.md §6`). Поднимается
профилем Compose, по умолчанию выключен:

```powershell
docker compose -f deploy/docker-compose.yml --profile monitoring up -d
```

| Компонент | Адрес | Что внутри |
|---|---|---|
| Prometheus | http://localhost:9091 | сбор `/metrics` с `server:9090` каждые 15 с, retention 15 дней |
| Grafana | http://localhost:3000 | datasource + дашборд «Cipher Talk — сервер» (4 панели), admin/`cipher_admin` |

## Файлы

| Файл | Назначение |
|---|---|
| `prometheus.yml` | scrape-конфиг: job `cipher-server`, `metrics_path: /metrics` |
| `alerts.yml` | 5 алертов: сервер недоступен, readiness 503, p95 > 200 мс, доля 5xx > 2%, отсутствие трафика |
| `grafana/provisioning/datasources/prometheus.yml` | datasource с фиксированным `uid: prometheus` |
| `grafana/provisioning/dashboards/default.yml` | автозагрузка дашбордов из каталога |
| `grafana/dashboards/cipher-server.json` | дашборд: RPS по маршрутам, p50/p95 задержки, доля 5xx, запросы «в полёте» |

## Важно про пороги

Порог `p95 > 200 мс` взят из ТЗ (`docs/00-spec.md §6`). После первого
нагрузочного прогона на этапе 2 пороги нужно пересмотреть: локальный прогон и
прод под нагрузкой дают разные цифры, а ложные алерты быстро обесценивают
мониторинг.

## Метрики, которые отдаёт сервер

| Метрика | Тип | Метки |
|---|---|---|
| `cipher_http_requests_total` | counter | `method`, `path` (шаблон маршрута), `status` |
| `cipher_http_request_duration_seconds` | histogram | те же |
| `cipher_http_requests_in_flight` | gauge | — |

Персональных данных в метках нет: ни `user_id`, ни `chat_id`. `path` — шаблон
маршрута, поэтому кардинальность ограничена числом роутов.

## Чего здесь пока нет

- Kubernetes-манифестов и Alertmanager (уведомления в Telegram/почту);
- трейсов (OTLP/Jaeger) — появятся, когда будет что трассировать (этап 2);
- SLO-дэшборда и recording rules — после первых замеров.
