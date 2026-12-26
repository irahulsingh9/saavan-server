# Saavan Music Security

Master index for the security implementation. This follows the 17-section Saavan security plan.

- [Status matrix](docs/security/SECURITY_STATUS.md) - every section, state, evidence and owner.
- [Operations runbook](docs/security/OPERATIONS.md) - Windows hardening, network/WAF/DDoS, PostgreSQL, monitoring, backups and DR.
- [Incident response](docs/security/INCIDENT_RESPONSE.md)
- [Testing, DevSecOps and release checklist](docs/security/TESTING_RELEASE.md)

## Scripts

- `scripts/db/roles.sql` - least-privilege PostgreSQL roles (`saavan_app`, `saavan_readonly`, `saavan_backup`, `saavan_admin`).
- `scripts/db/postgresql.conf.example`, `scripts/db/pg_hba.conf.example` - private network, TLS, SCRAM.
- `scripts/backup/backup-db.ps1`, `scripts/backup/restore-db.ps1` - encrypted backups with checksum verification.
- `scripts/windows/harden-server.ps1` - firewall, RDP restriction, PowerShell logging, audit policy.
- `scripts/security/rotate-jwt-keys.ps1` - JWT key rotation (old public key stays valid for active tokens).
- `scripts/backup/backup-music.ps1` - encrypted music folder backup.
- `deploy/nginx/saavan.conf` - HTTPS reverse proxy with TLS 1.2/1.3, rate limits, request limits, attack-pattern blocks.
- `scripts/monitoring/prometheus.yml.example` - Prometheus scrape example.

## Backend security (Spring module)

- Access tokens: RS256 JWT, 15 minutes, issuer/audience validated.
- Refresh tokens: random 256-bit, stored hashed, 30 days, rotate on use, reuse revokes the family.
- Endpoints: `POST /auth/otp/request`, `POST /auth/otp/verify`, `POST /auth/token/refresh`, `POST /auth/logout`, `POST /auth/logout-all`.
- Music: `GET /music/tracks` needs `Authorization: Bearer <accessToken>`; `streamUrl` is HMAC signed and valid 5 minutes. `GET /music/stream/{id}?expires=...&sig=...` rejects missing, tampered or expired links with 403. `POST /music/plays` (`trackId`, `secondsPlayed`) records a play for analytics.
- OTP: 6 digits from `SecureRandom`, HMAC-SHA256 hash, 5-minute expiry, 5 tries, 60-second resend cooldown, phone + IP rate limits. Console SMS masks the OTP unless `SAAVAN_SMS_SHOW_OTP=true` (development only).

## Production environment variables

Set these on the server; never commit real values:

```
SAAVAN_DB_URL=jdbc:postgresql://127.0.0.1:5432/saavan
SAAVAN_DB_USER=saavan_app
SAAVAN_DB_PASSWORD=<strong password>
SAAVAN_JWT_KEY_DIR=<private folder for jwt-private.pem / jwt-public.pem>
SAAVAN_OTP_HMAC_KEY=<long random secret>
SAAVAN_STREAM_SECRET=<long random secret>
SAAVAN_SMS_SHOW_OTP=false
SAAVAN_TRUST_PROXY=true   # only behind deploy/nginx/saavan.conf
```

The base `application.yml` has no default secrets: the backend refuses to start until these env vars are set. For local work only, run with `SPRING_PROFILES_ACTIVE=dev` (uses `application-dev.yml` with local defaults). Local role passwords are in the gitignored `.env.local`.

Android client security is in the `saavan-android` repo (`SecureTokenStore`, network security config, release R8/signing settings).
