-- VEYRA Browser Super Admin D1 Schema
-- All queries in src/index.js use parameterized bindings.

CREATE TABLE IF NOT EXISTS admin_sessions (
    session_id TEXT PRIMARY KEY,
    email TEXT NOT NULL,
    uid TEXT,
    role TEXT NOT NULL,
    auth_provider TEXT NOT NULL,
    issued_at INTEGER NOT NULL,
    expires_at INTEGER NOT NULL,
    revoked_at INTEGER,
    client_ip_hash TEXT
);

CREATE INDEX IF NOT EXISTS idx_admin_sessions_expires
    ON admin_sessions (expires_at);

CREATE TABLE IF NOT EXISTS admin_used_tokens (
    token_hash TEXT PRIMARY KEY,
    used_at INTEGER NOT NULL,
    expires_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_admin_used_tokens_expires
    ON admin_used_tokens (expires_at);

CREATE TABLE IF NOT EXISTS admin_rate_limits (
    bucket_key TEXT PRIMARY KEY,
    count INTEGER NOT NULL,
    window_start INTEGER NOT NULL,
    expires_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS webmaster_submissions (
    id TEXT PRIMARY KEY,
    target_type TEXT NOT NULL, -- 'domain' | 'url'
    target_value TEXT NOT NULL UNIQUE,
    normalized_domain TEXT NOT NULL,
    status TEXT NOT NULL, -- 'PENDING_SUBMISSION' | 'SUBMITTED' | 'INDEXED' | 'FAILED' | 'REMOVED' | 'WEBMASTER_OVERRIDE_NOT_CONFIGURED'
    upstream_status_code INTEGER,
    upstream_message TEXT,
    last_action TEXT NOT NULL,
    requested_by TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_webmaster_submissions_status
    ON webmaster_submissions (status, updated_at DESC);

CREATE TABLE IF NOT EXISTS webmaster_history (
    id TEXT PRIMARY KEY,
    submission_id TEXT,
    target_value TEXT NOT NULL,
    action TEXT NOT NULL, -- 'submit_domain' | 'submit_url' | 'bulk_submit' | 'retry_failed' | 'reindex' | 'remove_url'
    result_status TEXT NOT NULL,
    upstream_status_code INTEGER,
    detail TEXT,
    actor_email TEXT NOT NULL,
    created_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_webmaster_history_created
    ON webmaster_history (created_at DESC);

CREATE TABLE IF NOT EXISTS app_updates (
    id TEXT PRIMARY KEY,
    version_name TEXT NOT NULL,
    version_code INTEGER NOT NULL,
    release_notes TEXT NOT NULL,
    apk_download_url TEXT NOT NULL,
    sha256_checksum TEXT,
    force_update INTEGER NOT NULL DEFAULT 0,
    min_supported_version_code INTEGER,
    status TEXT NOT NULL, -- 'DRAFT' | 'PUBLISHED' | 'UNPUBLISHED'
    created_by TEXT NOT NULL,
    published_by TEXT,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    published_at INTEGER
);

CREATE INDEX IF NOT EXISTS idx_app_updates_status
    ON app_updates (status, version_code DESC);

CREATE TABLE IF NOT EXISTS notifications (
    id TEXT PRIMARY KEY,
    idempotency_key TEXT UNIQUE,
    title TEXT NOT NULL,
    message TEXT NOT NULL,
    category TEXT NOT NULL, -- 'ANNOUNCEMENT' | 'UPDATE' | 'SECURITY' | 'SUBSCRIPTION' | 'FEATURE' | 'MAINTENANCE'
    audience TEXT NOT NULL, -- 'ALL' | 'PREMIUM' | 'FREE' | 'ADMINS'
    action_url TEXT,
    status TEXT NOT NULL, -- 'DRAFT' | 'PUBLISHED'
    delivery_status TEXT NOT NULL, -- 'NOT_SENT' | 'SENT_FCM' | 'PENDING_FCM_CONFIG' | 'FCM_FAILED'
    delivery_detail TEXT,
    created_by TEXT NOT NULL,
    published_by TEXT,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    published_at INTEGER
);

CREATE INDEX IF NOT EXISTS idx_notifications_created
    ON notifications (created_at DESC);

CREATE TABLE IF NOT EXISTS notification_deliveries (
    id TEXT PRIMARY KEY,
    notification_id TEXT NOT NULL,
    channel TEXT NOT NULL, -- 'FCM_HTTP_V1'
    audience TEXT NOT NULL,
    status TEXT NOT NULL, -- 'SENT' | 'PENDING_FCM_CONFIG' | 'FAILED'
    provider_message_id TEXT,
    error_message TEXT,
    attempted_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_notification_deliveries_notif
    ON notification_deliveries (notification_id, attempted_at DESC);

CREATE TABLE IF NOT EXISTS admin_users_directory (
    user_id TEXT PRIMARY KEY,
    email TEXT NOT NULL,
    display_name TEXT,
    account_status TEXT NOT NULL DEFAULT 'ACTIVE', -- 'ACTIVE' | 'SUSPENDED' | 'DISABLED'
    is_premium INTEGER NOT NULL DEFAULT 0,
    subscription_plan TEXT,
    subscription_status TEXT,
    registered_at INTEGER,
    last_seen_at INTEGER,
    updated_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_admin_users_email
    ON admin_users_directory (email);

CREATE TABLE IF NOT EXISTS admin_audit_logs (
    id TEXT PRIMARY KEY,
    actor_email TEXT NOT NULL,
    actor_role TEXT NOT NULL,
    action TEXT NOT NULL,
    target_type TEXT,
    target_id TEXT,
    outcome TEXT NOT NULL, -- 'SUCCESS' | 'DENIED' | 'FAILED'
    summary TEXT NOT NULL,
    metadata_json TEXT,
    client_ip_hash TEXT,
    created_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_admin_audit_logs_created
    ON admin_audit_logs (created_at DESC);

-- Enforce append-only immutability on audit logs at the database layer.
CREATE TRIGGER IF NOT EXISTS trg_admin_audit_logs_no_update
BEFORE UPDATE ON admin_audit_logs
BEGIN
    SELECT RAISE(ABORT, 'admin_audit_logs is append-only');
END;

CREATE TRIGGER IF NOT EXISTS trg_admin_audit_logs_no_delete
BEFORE DELETE ON admin_audit_logs
BEGIN
    SELECT RAISE(ABORT, 'admin_audit_logs is append-only');
END;
