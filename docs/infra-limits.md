# Infrastructure Limits and Escalation

Verified: 2026-11-21 against the Supabase pricing page and docs. Re-check before
every release; free-tier numbers change.

## 1. Supabase Free plan

| Resource | Limit | Impact on Cipher Talk |
|---|---|---|
| Active projects | 2 | one development project, one production project |
| Database size | 500 MB | ciphertext only; guests expire after 30 days |
| File storage | 1 GB total | hard quota; show usage in the UI |
| Max file size | 50 MB | v1 upload cap; 2 GB is a paid/self-hosted roadmap item |
| Egress | 5 GB/month | media is the dominant cost; no autoplay of large files |
| Cached egress | 5 GB/month | avatars and previews only |
| Monthly active users | 50,000 | sufficient for v1 |
| Realtime peak connections | 200 | one channel per user, not per chat |
| Realtime messages | 2,000,000/month | typing/presence must be throttled |
| Edge Function invocations | 500,000/month | never call a function per message |
| Edge Function CPU time | 2 s per request | batch push, no heavy crypto server-side |
| Edge Function wall clock | 150 s | cleanup jobs must paginate |
| Edge Function bundle | 20 MB | keep dependencies small |
| Backups | none | documented export procedure required |
| Log retention | 1 day | ship important audit events to a table |
| Inactivity | project pauses after 7 days | production risk on Free |

## 2. Consequences for the design

### 2.1 Attachments

The specification asks for 2 GB per file. The Free plan caps a single object at
50 MB and total storage at 1 GB, so the requirement is impossible on Free.

Decision:

- v1 hard cap: **50 MB per file**, **1 GB per project**.
- The upload pipeline is chunked and resumable from the first version (6 MB
  chunks stored as separate objects) so a paid plan can raise the cap by
  configuration, not by redesign.
- The UI displays the real limit and remaining quota.
- 2 GB is tracked in `docs/roadmap.md` as a paid/self-hosted feature.

### 2.2 Realtime

- One private channel per account: `user:{account_id}`. Chat-level fan-out is
  done by the client after receiving `message.new`, not by subscribing to every
  chat.
- `postgres_changes` is used for message inserts; RLS filters rows per
  subscriber.
- Typing and presence events are throttled: typing at most once per 3 seconds,
  presence heartbeat at most once per 30 seconds.
- Group presence is shown only for the open chat and only for groups up to 50
  members.

### 2.3 Edge Functions

- Push notifications are batched: one invocation handles up to 100 device
  tokens.
- Guest provisioning is one invocation per guest, rate-limited to 10 per IP per
  hour.
- Cleanup runs as a `pg_cron` job, not as a per-request function.
- No message content ever passes through an Edge Function.

### 2.4 Project pausing

A Free project pauses after seven days without activity. This is acceptable for
development, not for a public production service. The production launch
checklist requires either a Pro project or a self-hosted deployment.

## 3. Thresholds and alerts

Track these values weekly (SQL + Supabase dashboard):

| Metric | Warning | Critical | Action |
|---|---|---|---|
| Database size | 70% (350 MB) | 85% (425 MB) | archive old messages, raise plan |
| Storage | 70% (700 MB) | 85% (850 MB) | lower attachment cap, raise plan |
| Egress | 70% (3.5 GB) | 85% (4.25 GB) | disable media previews, raise plan |
| Realtime messages | 70% (1.4M) | 85% (1.7M) | increase throttling |
| Edge invocations | 70% (350k) | 85% (425k) | batch more aggressively |
| Peak connections | 70% (140) | 85% (170) | move presence to a coarser model |

## 4. Escalation procedure

1. **Measure.** Record the metric, the trend and the projected date of
   exhaustion.
2. **Reduce.** Apply the documented mitigation (retention, throttling, lower
   caps). No code changes to RLS or the API layer.
3. **Upgrade.** Move to Supabase Pro if the product needs the headroom.
4. **Self-host.** If cost or policy requires it, deploy self-hosted Supabase.
   The schema, RLS policies and Edge Functions are portable; only the hostname
   and keys change.
5. **Storage split.** If only storage is the bottleneck, move attachments to
   another S3-compatible provider behind the `StorageBackend` abstraction.

The migration path is intentionally provider-isolated: clients speak PostgREST
and Realtime contracts, not Supabase-specific SDK internals. RLS remains the
single authorization mechanism in every option.

## 5. What is never stored on the server

- private identity keys, signed-prekey private parts, one-time prekey private
  parts;
- message plaintext, file plaintext, file keys;
- passwords (Supabase Auth stores only its own hash);
- call media (peer-to-peer; TURN relays encrypted DTLS-SRTP).

The server sees who talks to whom, when, message sizes and attachment sizes.
This is stated honestly in the privacy policy on the site.
