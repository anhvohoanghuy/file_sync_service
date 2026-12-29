> **Microservices branch:** see [MICROSERVICES.md](MICROSERVICES.md) for current architecture and deployment. The rest of this document records the original implementation before Auth and Identity were extracted.

# Syncfile - DDD architecture and client interfaces

## Context map

- identity_context: users, credentials, roles and permissions. Owns registration and identity lookups. Its public application contracts expose identity snapshots to auth.
- auth: authentication, JWT, refresh sessions, rotation/replay revocation. Depends on identity application contracts, not identity persistence or aggregate internals.
- file_context: uploaded-file aggregate, relative paths, upload lifecycle, catalog and ownership. Application orchestration uses storage and expiry ports; infrastructure implements JPA, MinIO and Redis. Controllers adapt HTTP.
- common: shared error vocabulary; HTTP status mapping is at the boundary.

Within each context, domain contains business state and invariants; application contains use cases, DTOs and ports; infrastructure contains persistence and integrations; presentation contains HTTP adapters. This continues the existing identity/auth slice ported from feat1 (commit 964d62a). The original REST auth and multipart upload routes remain compatible.

## API/UI

Existing auth and multipart uploads plus GET /users/me, GET /files, GET /files/{id}, GET /files/{id}/download, DELETE /files/{id}. Catalog is owner-scoped. Download is available only for completed files. DELETE is metadata-only (soft delete), not a remote erasure or local delete. Duplicate upload paths are renamed non-destructively; empty files are supported by the web uploader. Upload lifecycle and refresh session updates are guarded against concurrent changes.

Web: login/register, upload queue, file browser, folders, filter/search, device and file-status summaries, download and soft delete. Desktop: Java 17 Swing, actual background upload watcher, folder selection, local progress/error and manifest snapshots. Desktop GUI: java -jar target/file_sync_client-0.0.1-SNAPSHOT.jar --gui (in the desktop client repo).

## Verification

Run the backend tests with mvnw.cmd test. Domain and architecture tests and an isolated HTTP/JPA test use H2 plus test storage/timeout adapters. Docker-based MinIO integration requires a working Docker engine; MySQL/Redis/MinIO production behavior must be tested separately.

## Not yet implemented

This is an upload-oriented client rather than a bidirectional synchronization engine. Remote-to-local apply, durable change log/outbox, true version history, conflict resolution, restore/trash retention, device registration/presence and migration tooling remain separate features. The web device summary derives from stored file metadata, not live device presence. Database/Redis/object storage are separate systems; crash-safe compensation/outbox is still required for cross-system consistency. Review production secret configuration before deployment.