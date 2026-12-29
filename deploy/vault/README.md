# Vault Agent sidecar – File Sync (framework-independent)

Bản triển khai Docker Compose tách secret khỏi file .env, Docker Config.Env, image và Git. Không cần Spring Vault, không sửa source Java/React/Lua của các ứng dụng. Đây là một **stack lab riêng** với dữ liệu tạo mới; không thay thế stack microservice đang chạy, không tự migrate production.

## Thành phần và quyền

| Service | Đường dẫn KV v2 | Quyền |
|---|---|---|
| Gateway | relay/data/gateway | rate-limit HMAC, rate Redis credential |
| Auth | relay/data/auth-service | Auth DB, Redis phiên, OAuth client secret, JWT RSA private/public, internal token |
| Identity | relay/data/identity-service | Identity DB, Redis account state, JWT public, internal token |
| File Sync | relay/data/filesync | File DB, Redis read/session + upload timers, MinIO, admin, JWT public, internal token |
| 3 MySQL | relay/data/auth-db, identity-db, files-db | root/app password của DB tương ứng |
| Redis security, rate | relay/data/security-redis, rate-redis | mật khẩu Redis riêng; ACL ở security Redis |
| MinIO | relay/data/minio | thông tin quản trị storage lab |

```
                  Vault 2.2.3 (TLS + integrated Raft)
                    | mạng vault-control riêng |
      Agent auth    Agent identity    Agent files   Agent gateway
          | ghi          | ghi             | ghi          | ghi
       tmpfs A        tmpfs I          tmpfs F         tmpfs G
          | RO           | RO              | RO           | RO
         Auth          Identity         FileSync        OpenResty
```

10 Agent xác thực bằng AppRole riêng, token TTL 20 phút/max 1 giờ; SecretID lab có TTL 24 giờ. Mỗi policy chỉ `read` đúng 1 path KV. Không list toàn kho, không write. Agent chỉ kết nối mạng Vault; ứng dụng không có Vault token hoặc SecretID, không có network Vault. Agent ghi file `/run/relay-secrets/app.b64`, mode 0400, tmpfs named volume riêng; app mount ro. Không ghi token sink, không bật API proxy/listener của Agent. `bin/with-secrets.sh` kiểm whitelist key tĩnh trước khi giải mã base64 và export vào process con, không dùng shell eval/source. Base64 là encoding, không phải encryption. Secret thực tế vẫn nằm trong bộ nhớ process và bản sao tmpfs cần cho startup. File mất khi container cuối cùng không còn mount; tắt app riêng không xóa file nếu Agent còn chạy.

Redis security: mặc định user off. Auth có quyền ghi key auth:session:*; Identity có quyền ghi identity:account:* + đọc auth session; FileSync chỉ đọc 2 namespace trên và ghi file-upload:timeout:*. Rate Redis riêng. Các DB network chỉ service tương ứng truy cập. Gateway không có security Redis, chỉ có rate Redis.

**Giới hạn rõ ràng:** KMS/Transit ký JWT từ xa chưa tích hợp; private key chỉ ở path Auth và process Auth nhưng Auth bị chiếm quyền có thể dùng/trích xuất key. Internal service bearer hiện vẫn dùng chung giữa 3 backend theo bản microservice trước (lộ một service có thể ảnh hưởng inter-service API); bước tiếp theo nên thay bằng token theo cặp/audience/mTLS. MinIO root và file app credential lab giống nhau như stack trước; production dùng tài khoản bucket-scoped riêng. Bị root/Docker socket/host administrator chiếm quyền có thể đọc tất cả container/process; Vault nên ở máy/VM riêng, quản lý unseal shares/KMS ngoài host. Không có giải pháp sidecar nào ngăn một service đã bị chiếm quyền đọc chính secret của nó.

## Lab Windows đã kiểm thử

Checkout branch vault-sidecar-20261229; vào `deploy/vault`:

```powershell
python vaultctl.py prepare
docker compose -f compose.yaml up -d vault
python vaultctl.py init-lab
python vaultctl.py verify-policies
docker compose -f compose.yaml up -d --wait
python smoke.py
python smoke.py --rotate
```

Image app dùng các local tag đã build ở nhánh microservices-20261229: relay-auth-service:1.0.0, relay-identity-service:1.0.0, relay-file-sync-backend:microservices-1.0.0, relay-api-gateway:1.0.0, relay-file-sync-web:microservices-1.0.0. Build các repo/JAR/image đó trước nếu máy mới. MinIO image cục bộ là lab source build, chọn storage được hỗ trợ ở production. Vault image chính thức pin 2.2.3 digest.

Địa chỉ trên Windows local: Vault UI **https://localhost:18200/ui**, Gateway **http://localhost:28080**, Admin **http://localhost:28080/admin**, Web **http://localhost:23000** (đổi ô API server thành http://localhost:28080). Các cổng đều bind 127.0.0.1. Cert lab tự ký; dùng file `.runtime/tls/vault.crt` để xác thực TLS, không skip TLS; có thể trust cert riêng trên máy sau kiểm tra fingerprint. Userpass UI username `relayoperator`, mật khẩu xem ở terminal **cục bộ** bằng `python vaultctl.py show-operator-password`, không paste vào chat/git. Operator chỉ quản lý KV relay và cấp AppRole SecretID. Bootstrap root token bị revoke sau init. Recovery unseal key/operator password mã hóa bằng Windows DPAPI theo tài khoản Windows đang chạy tool. .runtime nằm ngoài Git; AppRole file chỉ từng Agent mount read-only và thư mục host có ACL. Lab 1 share/threshold 1 **không dùng cho production**.

Sau khi tắt toàn stack, Vault sẽ sealed:
```powershell
docker compose -f compose.yaml up -d vault
python vaultctl.py unseal-lab
# nếu SecretID quá 24h, cấp mới:
python vaultctl.py reseed
docker compose -f compose.yaml up -d --wait --force-recreate
```
Chỉ cần force-recreate khi cần nạp SecretID mới; data volumes không xóa. Stop giữ dữ liệu: `docker compose -f compose.yaml stop`. Không dùng down -v đối với dữ liệu cần giữ.

## Cập nhật secret và log

Sửa giá trị KV v2 đúng service trên UI. Agent render khoảng 30s; app đang chạy không tự reload env. Khi Agent đã update, restart đúng app: `docker compose -f compose.yaml restart filesync`. Đã test thực tế đổi ADMIN_PASSWORD: Agent cập nhật file, restart FileSync, password mới login được và password cũ bị từ chối. Lưu ý password DB/Redis cần đổi ở server đích và tất cả client liên quan theo lịch phối hợp; sửa KV đơn thuần không đổi mật khẩu DB. Tương tự RSA private/public cần kế hoạch rotate key & JWT. Không tự rotate production trong smoke.

- Vault audit device lưu JSON ở `/vault/logs/audit.log` trên volume audit riêng (mặc định secret data HMAC; vẫn coi log là nhạy cảm). Xem metadata an toàn: `python audit-summary.py --lines 200`, chỉ lỗi: `python audit-summary.py --errors-only --follow`. Policies, path, timestamp, status được hiển thị; không in payload, token, giá trị. 90 lần cross-path 403 đã ghi audit WARNING. Quản lý disk và log rotation riêng, chuyển log off-host trong production.
- `docker compose -f compose.yaml logs -f auth-service-agent auth-service`: log Agent auth/retry/TLS/render, wrapper INFO/WARN secret_load service/result không in giá trị. File thiếu thì startup exit 78. Healthcheck liveness không mở lại file mỗi 5s, test ứng dụng thực tế xác nhận readiness & credentials.
- Vault chỉ thấy API read, không thấy app mở file đã render. Trên **Ubuntu native Linux**, Falco rule tùy chọn `monitoring/falco-relay-secrets.yaml` theo dõi file open read thành công và ghi container/process/path, không log command line/env. Kiểm thử rule trên host Linux trước khi bật, chú ý Agent/startup hợp lệ cũng phát sinh sự kiện, có thể phân biệt bằng process/container và khung thời gian. Docker Desktop Windows không phù hợp để xác minh Falco syscall capture. Chưa cài Falco/auditd lên server thật, chưa kết nối email/webhook.
- Với auditd: dùng rule `-a always,exit -F arch=b64 -F dir=<host-volume-mountpoint> -F perm=r -F key=relay_secret` sau khi tmpfs đã mount, theo dõi thư mục để chịu được atomic file replacement. Lấy mountpoint thật bằng `docker volume inspect`, không đoán đường dẫn. `ausearch -k relay_secret -i`. Audit plugin nhận events qua stdin; ghi queue để gửi alert không block dispatcher. Mặc định chưa bật, cần native Ubuntu và quyền admin. Audit/Falco không bắt được việc process hợp lệ bị compromise và đọc secret đã nằm trong bộ nhớ.

## Ubuntu / production (chưa triển khai)

1. Đưa Vault lên VM riêng hoặc network quản trị kín; dùng TLS proper CA, data encrypted Raft, 3 hoặc 5 unseal shares với threshold phù hợp, sao lưu shares off-host, tắt swap hoặc bảo vệ host. Bản compose local 1 node không HA/auto-unseal; giữ vault bind loopback và truy cập UI qua SSH tunnel/VPN; userpass lab nên thay SSO/MFA. Không expose Vault/Portainer/admin công khai.
2. `sudo python3 vaultctl.py prepare` tạo thư mục bootstrap TLS; trên Linux chạy bước provisioning ở quyền operator root để file role được chown uid/gid 10001, private key Vault uid100. Dùng cert chuẩn thay cert lab nếu cần. `docker compose -f compose.yaml up -d vault`. Từ terminal operator (Vault CLI có VAULT_ADDR https://127.0.0.1:18200 và VAULT_CACERT), `vault operator init -key-shares=5 -key-threshold=3`; lưu các shares và root token an toàn, không log/paste. Unseal bằng 3 shares qua prompt. `sudo python3 vaultctl.py configure-existing-vault` tạo mount relay mới, policy/AppRoles và credential files, nhập admin token qua prompt. Lệnh từ chối ghi đè mount relay đang tồn tại. **Không seed lab values trên production**. Qua UI điền field chính xác theo service-secrets.json; chỉ dùng secret đúng môi trường, coordinate DB/Redis/MinIO/JWT tương ứng. Kiểm tra login operator rồi revoke root token (`vault token revoke -self` trong session root).
3. Agent credential delivery production nên dùng wrapped SecretID ngắn hạn chỉ cấp cho đúng Agent hoặc workload identity/mTLS; lab mount 24h vì Docker Compose standalone. Reseed và restart Agent khi expiry, không lưu long-lived root token. Tách policy admin giữa dự án/dev/prod.
4. Dựng mới database/snapshot staging từ `MICROSERVICES.md` theo đúng migration; giữ UUID/file keys, không gắn nhầm volume production. Kiểm thử AppRole cross-read deny, Redis ACL, file operations, role/version, logout, rotate, recovery và real Google OAuth trước cutover; không tự động đổi route domain. Giữ source/images cũ và snapshot DB+MinIO rollback. Nếu dùng nhiều host/replica Auth/Identity/FileSync phải giải quyết distributed coordination và key rotation; đây vẫn là single-replica.

Tham khảo: [Vault Agent templates](https://developer.hashicorp.com/vault/docs/agent-and-proxy/agent/template), [AppRole](https://developer.hashicorp.com/vault/docs/auth/approle), [Vault hardening](https://developer.hashicorp.com/vault/docs/concepts/production-hardening), [Falco Linux](https://falco.org/try-falco-on-ubuntu/).
