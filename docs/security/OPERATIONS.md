# Saavan Security Operations

Covers plan sections 2, 3, 6, 9, 10, 11. Everything here runs on the real server or network.

## 1. Windows Server hardening (section 2)

Run `scripts/windows/harden-server.ps1 -AdminIp <authorized ip>` from an elevated PowerShell on the server. Then finish this checklist manually:

- [ ] Install all Windows security updates; enable automatic updates.
- [ ] Microsoft Defender real-time protection is on; check signature date.
- [ ] Windows Firewall is on for Domain, Private, Public; default inbound = Block.
- [ ] Allowed inbound ports only: 443 (public HTTPS), 80 (redirect to HTTPS if used), 3389 only from VPN or admin IP.
- [ ] No inbound allow rule for 8081 (Java) or 5432 (PostgreSQL). Backend is reachable only through the reverse proxy.
- [ ] Disable RDP when a VPN is available; otherwise restrict it as above. Never expose RDP to the internet.
- [ ] Use a normal account for routine work. Keep a separate administrator account for admin tasks. Create a dedicated service account to run the backend and database.
- [ ] Turn on BitLocker for system and data volumes. Store recovery keys offline, not on the server.
- [ ] Enable Windows Event Log forwarding, PowerShell script block logging, audit policy (logon, process creation).
- [ ] Remove or disable unused Windows services and features.
- [ ] Allow software installs only to administrators.
- [ ] Review running processes and startup services monthly.

Recovery test: restore one file from backup and confirm it opens. Write down the result and date.

## 2. Network architecture (section 3 and 9)

Flow: Internet -> router firewall -> reverse proxy + WAF (HTTPS) -> Spring backend (8081, localhost) -> PostgreSQL (5432, localhost/private network) and private music storage.

- Database and music files live on private storage, never inside the web root.
- Reverse proxy: nginx config is in `deploy/nginx/saavan.conf` (TLS 1.2/1.3, rate limits, 64k body limit, method and attack-pattern blocks, only `/auth/`, `/music/`, `/health`, `/ready` exposed). Set real domain and certificate paths, then set `SAAVAN_TRUST_PROXY=true` on the backend. Alternatively use IIS ARR with a WAF module.
- WAF rules: block path traversal, SQL-injection patterns, oversized bodies, bad methods. Log blocked requests.
- Rate limits at the proxy as a second layer (for example 30 requests/minute per IP for auth paths).
- Default-deny inbound firewall rules on the router and the Windows firewall.
- Network segmentation: public zone (proxy), app zone (backend), data zone (PostgreSQL, music storage), management zone (VPN, monitoring, backups).
- IDS/IPS: Suricata on the perimeter or mirrored port; alert to the security channel.
- DDoS: local rules cannot stop bandwidth flooding. Ask the ISP for DDoS mitigation or use their scrubbing service. Keep 80/443 rate limits and connection limits on the proxy.
- Administrative access (RDP, SSH, dashboard) only through a VPN or an allow-listed admin IP.

## 3. PostgreSQL (section 6)

1. Keep PostgreSQL bound to `localhost` (see `scripts/db/postgresql.conf.example`). Put it on a private interface if the app server is separate.
2. Apply `scripts/db/roles.sql` as superuser with strong passwords:
   `psql -h 127.0.0.1 -U postgres -d saavan -v ON_ERROR_STOP=1 -v app_pw=... -v readonly_pw=... -v backup_pw=... -v admin_pw=... -f scripts/db/roles.sql`
3. Roles: `saavan_app` (DML only), `saavan_readonly` (SELECT), `saavan_backup` (read-all for backups), `saavan_admin` (non-superuser, DDL/migrations).
4. Run Flyway migrations as `saavan_admin` (or apply them during deployment), never the app role.
5. Enable TLS and SCRAM-SHA-256 (`postgresql.conf.example`, `pg_hba.conf.example`). Generate the server certificate, keep the key private.
6. Never start the app with postgres superuser credentials in production.
7. Set production environment variables for the backend:
   `SAAVAN_DB_URL`, `SAAVAN_DB_USER=saavan_app`, `SAAVAN_DB_PASSWORD`, `SAAVAN_JWT_KEY_DIR`, `SAAVAN_OTP_HMAC_KEY`, `SAAVAN_STREAM_SECRET`.
   Keep `SAAVAN_SMS_SHOW_OTP=false` in production. Set `SAAVAN_TRUST_PROXY=true` only when behind the nginx proxy.
   The base config has no default secrets and will not start without these variables. Local dev uses `SPRING_PROFILES_ACTIVE=dev` instead.
   Rotate JWT keys with `scripts/security/rotate-jwt-keys.ps1` then restart the backend.
8. Audit permissions every month: `\dp` and `pg_roles`.

## 4. Monitoring and alerts (section 10)

Recommended tools on separate monitoring hosts or segregated VLANs (check Windows Server support and current versions before installing):

- Wazuh agent on the server (endpoint visibility, file integrity monitoring, log collection).
- Suricata for network IDS/IPS.
- Prometheus + Grafana for metrics dashboards from Spring Actuator (`/actuator/prometheus` requires adding the micrometer registry before use).
- Windows Defender events and Windows Event Logs forwarded to Wazuh.
- OWASP ZAP for application scanning from an authorized test host.

Alert on:
- Many failed login or OTP verify failures, unusual OTP request volume, one IP hitting many phone numbers (see `audit_logs` table events `otp_failed`, `otp_locked`, `otp_cooldown_blocked`, `refresh_reuse_detected`).
- New or unexpected admin logons, new local admin accounts, RDP logons outside the VPN.
- Unexpected database connections or new DB roles.
- New processes on the server, Defender malware detections, high CPU/RAM, unusual outbound traffic.
- Backup job failures, checksum mismatch, missing backup files.
- Firewall or proxy config changes.

Protect logs: forward them off the server, restrict write access, and never log passwords, OTP codes or tokens. Audit `audit_logs` for secrets before sharing.

## 5. Backup and disaster recovery (section 11)

3-2-1 rule: 3 copies, 2 different media, 1 offsite/immutable.

- Daily encrypted PostgreSQL dump: `scripts/backup/backup-db.ps1` (needs `pg_dump`, `openssl`, `PGPASSWORD` for `saavan_backup`, `SAAVAN_BACKUP_KEY`). It writes `<db>-<stamp>.dump.enc` and `.sha256`, removes raw dumps, and prunes files older than `KeepDays`.
- WAL archiving: set `archive_mode = on` and `archive_command` in `postgresql.conf` to copy WAL files to an encrypted backup folder for point-in-time recovery.
- Music storage: weekly full copy and daily incremental copy of the private music folder to encrypted backup storage (same encrypt + checksum steps). Keep one offline/immutable copy.
- Separate backup credentials (`saavan_backup`) and a separate backup key stored offline.
- Verify backups: run `scripts/backup/restore-db.ps1 -BackupFile <file>` on a staging/test database monthly. Check the SHA-256 file first; the script rejects a checksum mismatch.
- Targets (agree with the owner and write them here): RPO <= 24 hours, RTO <= 4 hours, maximum acceptable data loss = one day of plays/accounts, maximum downtime = 4 hours. Adjust to business needs.
- Full recovery test: restore database, music folder, `.env`/keys (`security-keys/`, HMAC keys, stream secret), and reverse proxy config; start the backend; check login and streaming; record the date and result.
