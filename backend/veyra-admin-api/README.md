# VEYRA Super Admin API (`veyra-admin-api`)

Standalone Cloudflare Worker backing the VEYRA Browser Super Admin Control Center.
Completely isolated from `veyra-webmaster-api` and `veyra-payments-api`.

- **Base URL:** `https://veyra-admin-api.auralearning.workers.dev`
- **Organization:** `AURA COMMUNITY ACT`
- **Initial Super Admin:** `auracommunityact@gmail.com` (`SUPER_ADMIN`)
- **Database:** Cloudflare D1 (`ADMIN_DB`)

## 1. Endpoints

| Method | Path | Auth | Description |
| --- | --- | --- | --- |
| `GET` | `/health` | Public | Worker readiness & D1/secret status (never leaks secret values). |
| `POST` | `/v1/auth/google` | Public (ID Token) | Cryptographically verifies Google OAuth2 or Firebase ID token, checks exact `SUPER_ADMIN_EMAIL` + `email_verified`, blocks replays, issues short-lived HMAC-SHA256 D1-backed session token. |
| `GET` | `/v1/admin/me` | Bearer Admin Session | Returns server-verified Super Admin identity & role. |
| `GET` | `/v1/admin/dashboard` | Bearer Admin Session | Live metrics (or `null` when directory unconfigured), live health probes for Webmaster & Payments Workers, recent notifications & logs. |
| `GET` | `/v1/admin/webmaster/sites` | Bearer Admin Session | Lists tracked domains/URLs and submission history. |
| `POST` | `/v1/admin/webmaster/index` | Bearer Admin Session | Actions: `submit_domain`, `submit_url`, `bulk_submit`, `retry_failed`, `reindex`, `remove_url`. |
| `GET` | `/v1/admin/updates` | Bearer Admin Session | Lists APK update drafts, published releases, and unpublished releases. |
| `POST` | `/v1/admin/updates` | Bearer Admin Session | Actions: `save_draft` (never auto-publishes), `publish` (requires `confirm_publish: true`), `unpublish`. |
| `GET` | `/v1/admin/notifications` | Bearer Admin Session | Lists notifications across 6 categories and FCM delivery logs. |
| `POST` | `/v1/admin/notifications` | Bearer Admin Session | Actions: `save_draft` (never auto-publishes), `publish` (requires `confirm_publish: true`, supports `idempotency_key`). |
| `GET` | `/v1/admin/users` | Bearer Admin Session | Read-only user directory search (`?q=`). Excludes passwords, tokens, and arbitrary deletion. |
| `GET` | `/v1/admin/logs` | Bearer Admin Session | Append-only audit logs (immutability enforced by SQLite triggers). |

## 2. Manual Setup & Deployment Commands

Do **not** deploy automatically until D1 and secrets are configured.

```bash
cd backend/veyra-admin-api

# 1. Create dedicated D1 database and copy the returned database_id into wrangler.toml
npx wrangler d1 create veyra-admin-db

# 2. Apply schema (includes append-only triggers on admin_audit_logs)
npx wrangler d1 execute veyra-admin-db --remote --file=schema.sql

# 3. Configure required encrypted Worker secrets
npx wrangler secret put ADMIN_SESSION_SECRET       # Random 32+ byte secret
npx wrangler secret put WEBMASTER_ADMIN_SECRET     # Shared key matching opt-in Webmaster override

# 4. Optional secrets
npx wrangler secret put GOOGLE_CLIENT_ID           # Needed only if sending raw Google OAuth2 ID tokens
npx wrangler secret put FCM_PROJECT_ID             # Required for live FCM HTTP v1 push dispatch
npx wrangler secret put FCM_SERVICE_ACCOUNT_JSON   # Required for live FCM HTTP v1 push dispatch

# 5. Run tests & deploy manually
node --test test/admin-worker.test.mjs
npx wrangler deploy --dry-run
npx wrangler deploy
```

## 3. Opt-In Webmaster Override Contract (Existing Worker Unmodified)

The existing `veyra-webmaster-api` Worker is **not modified** by this project.
Until you explicitly add the following opt-in server-to-server endpoint to `veyra-webmaster-api`, submissions from the Admin Control Center are persisted in D1 with status `WEBMASTER_OVERRIDE_NOT_CONFIGURED` (never falsely marked `INDEXED`).

- Endpoint: `POST https://veyra-webmaster-api.auralearning.workers.dev/v1/admin/webmaster/override`
- Header: `X-Veyra-Admin-Key: <WEBMASTER_ADMIN_SECRET>`
- Body: `{ action, target_type, target_value, domain, requested_by }`
- Response: `{ indexed: boolean, removed?: boolean, status: "INDEXED" | "SUBMITTED" | "REMOVED", message: string }`

## 4. Push Notifications (FCM HTTP v1)

The Android project currently uses foreground `WebsiteNotificationManager` only (no `firebase-messaging` SDK).
To enable live background push dispatch:

1. Add `firebase-messaging` to `app/build.gradle.kts` and subscribe users to topics (`veyra_all`, `veyra_premium`, `veyra_free`, `veyra_admins`).
2. Set `FCM_PROJECT_ID` and `FCM_SERVICE_ACCOUNT_JSON` secrets on `veyra-admin-api`.
3. Until configured, published notifications are stored in D1 and logged honestly as `PENDING_FCM_CONFIG`.
