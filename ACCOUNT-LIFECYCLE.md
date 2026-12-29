> **Microservices branch:** see [MICROSERVICES.md](MICROSERVICES.md) for current architecture and deployment. The rest of this document records the original implementation before Auth and Identity were extracted.

# Identity account lifecycle (File Sync)

The File Sync-specific identity_context owns lifecycle, not the shared authentication library or admin UI. Shared user UUID, credentials and JWT/refresh contracts remain compatible; the policy-aware IdentityAccess adapter denies all non-active states. Existing admin locked users are read as LOCKED, never auto-scheduled for deletion.

## State machine

- ACTIVE -> LOCKED: block authentication and protected requests immediately; revoke refresh sessions, cancel current upload/download streams, wait for their leases to settle; abort incomplete multipart uploads and remove transient parts. Completed files and metadata remain untouched indefinitely.
- ACTIVE/LOCKED -> DELETE_PENDING: immediately block as above and set purgeAfter = requestedAt + exactly 30 days (UTC). Repeating a delete request does not reset the date. No permanent object deletion before deadline.
- DELETE_PENDING -> LOCKED: explicit admin cancel before deadline, only after transfer drain completes. Remains locked until explicitly unlocked.
- LOCKED -> ACTIVE: only after transfer drain completes; ordinary unlock never cancels DELETE_PENDING.
- DELETE_PENDING -> PURGING -> DELETED: background job claims due accounts; strict MinIO deletion for UUID + "/" only, including versions and delete markers, with empty-prefix verification. If storage fails or an object is retained/locked, leave metadata and account blocked in PURGING, retry later. Only after verified storage deletion remove file metadata, reservations, credentials, user role links, refresh tokens, quota policy and user row. Retain minimal lifecycle tombstone UUID/status and pseudonymous admin audit for operation accountability; no email/password in tombstone.

## API

- Admin session + CSRF: PUT /admin/api/users/{id}/policy with locked true/false, quotaBytes. 204 if settled; 202 if transfer drain pending.
- DELETE /admin/api/users/{id}?confirm={exact UUID}: 202 with lifecycle state and purgeAfter, works for all users. Confirmation is exact UUID. UI requires typing the UUID.
- POST /admin/api/users/{id}/cancel-delete: returns LOCKED before deadline if settled.
- Authenticated local user: DELETE /users/me JSON {"confirm":"<own UUID>","username":"<local username>","password":"<current password>"}; reauth must match same account. Google-only users require admin request (do not bypass reauth). No actual deletion until 30 days.
- Admin users API exposes lifecycleStatus, purgeAfter, drainPending.

## Concurrency and deployment

Freeze in AccountTransfers closes admission before durable lifecycle state transaction, then cancels active lease resources and waits up to 30 seconds. Cancellation closes underlying read/write streams and checks cancellation in stream reads; a storage driver may take time to return. Do not report drained while leases remain. Pending drain is persisted and retried by the scheduled job. A request already completed before lock is not deleted; unverified uploads are aborted. Completed account data remains until retention expires, including soft-deleted objects. Existing access tokens are rejected while blocked; normal access JWT may still be valid until expiration if admin unlocks quickly, refresh sessions were revoked.

Gate is single-process, matching current multipart backend. Do not run multiple API replicas until account freeze and upload operation coordination are distributed (or use a durable session/transfer coordinator). Single replica must own all file writes; MinIO direct user writes are not supported. Job checks due time on server UTC and never accepts client-provided purge dates. Initial delay 60 seconds, interval 5 minutes (configurable via app.identity.job-* properties). All destructive tests use isolated H2 and fake storage; no production data touched. Before deploy back up DB and MinIO, drain uploads, verify schema and MinIO list/delete version permissions. Hibernate update creates file_sync_account_lifecycle; for production use tracked migration.

Physical object purging is irreversible after deadline. Storage retention/object lock can prevent erasure, in which case metadata remains blocked until retry succeeds.

The MinIO Java SDK purge targets stored objects/versions. Configure the bucket to expire abandoned internal S3 multipart uploads according to your retention policy; those uncommitted server-side sessions are distinct from File Sync part objects. The opt-in MinioAccountPurgeSmokeTest requires a disposable loopback MinIO; never point it at production.

The web client clears the matching local session and stops all queued transfers on a terminal refresh denial or ACCOUNT_LOCKED. Desktop invalidates its process-local session on terminal authentication failure and shuts down worker/watcher intake after the active part settlement; restart/re-login explicitly after admin unlock.
