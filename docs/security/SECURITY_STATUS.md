# Saavan Music - Security Plan Status

Master matrix for the 17-section security plan. Status meanings:

- **Done in code**: implemented in the repo and tested here.
- **Script ready**: runbook or script is in the repo, but it must be run on the real server or network by an administrator.
- **Manual / external**: depends on the physical server, ISP or third-party account; cannot be done in this repo.

| # | Section | Status | Where / evidence |
|---|---------|--------|------------------|
| 1 | Project objective | Defined | This folder, `SECURITY_STATUS.md` |
| 2 | Windows Server infrastructure | Script ready + manual | `scripts/windows/harden-server.ps1`, checklist in `OPERATIONS.md` |
| 3 | Network architecture | Config ready + manual | `OPERATIONS.md`, `deploy/nginx/saavan.conf`, `scripts/db/pg_hba.conf.example` |
| 4 | Java backend security | Done in code | Spring Security + RS256 JWT, key rotation, refresh rotation, input checks, rate limits, audit logs, Flyway, size limits, dependency-check profile. See "Backend notes" |
| 5 | Self-hosted OTP security | Done in code | `OtpService`, `AuthController`, `ConsoleSmsSender`; tests in `server-spring/src/test` |
| 6 | PostgreSQL security | Script ready + partial | `scripts/db/roles.sql` (tested locally), `pg_hba.conf.example`, `postgresql.conf.example` |
| 7 | Android application security | Done in code | `saavan-android` (secure storage, no cleartext in release, R8, signing config) |
| 8 | Music storage and streaming | Done in code | JWT-protected track list, HMAC signed 5-minute stream URLs, 403 on unsigned/tampered; `POST /music/plays` records plays for analytics |
| 9 | WAF, DDoS, network attacks | Manual / external | `OPERATIONS.md`; ISP DDoS is external |
| 10 | Security monitoring and alerting | Manual + audit log | `audit_logs` table, `OPERATIONS.md` |
| 11 | Backup and disaster recovery | Script ready + manual | `scripts/backup/backup-db.ps1`, `restore-db.ps1`, `backup-music.ps1`, `OPERATIONS.md` |
| 12 | Security testing | Partial | Unit/HTTP tests run; penetration test and OWASP ZAP are manual (`TESTING_RELEASE.md`) |
| 13 | Development and deployment security | Partial | Required env secrets (dev profile separate), `.gitignore`, dependency-check profile; CI scanning still manual |
| 14 | Incident response | Documented | `INCIDENT_RESPONSE.md` |
| 15 | Team responsibilities | Documented | `SECURITY_STATUS.md` owners below |
| 16 | Release approval checklist | Documented | `TESTING_RELEASE.md` |
| 17 | Final project requirement | Ongoing | This matrix and linked files |

## Backend notes (section 4)

Implemented:
- Spring Security stateless filter chain, OAuth2 Resource Server with RS256 JWT.
- JWT issuer, audience, expiry and not-before validation. Access token 15 minutes.
- RS256 keys generated outside source in `security-keys/` (gitignored), `kid` header set.
- Refresh tokens: 256-bit random, stored only as SHA-256 hash, 30-day expiry, rotated on each use, reuse revokes the whole token family.
- Logout (one device) and logout-all (all sessions of a user).
- OTP: `SecureRandom`, HMAC-SHA256 verifier, 5-minute expiry, 5 attempts, 60-second resend cooldown, phone and IP rate limits, no OTP logging by default.
- Audit log table for login, OTP, refresh, logout events (no tokens or OTPs).
- Stream URLs are HMAC signed and expire in 5 minutes.
- Parameterized SQL everywhere; request body size limit 64 KB; secure headers; clean JSON errors.
- Flyway migrations V1 and V2.

Not done or partial:
- Argon2id password hashing and OWASP Java Encoder: this API has no password login and returns JSON only, so they were not added.
- JWT key rotation: `scripts/security/rotate-jwt-keys.ps1` saves the old public key and removes the current pair; on restart a new RSA pair is generated. The decoder accepts tokens signed by the current key or any `jwt-public-old-*.pem` key, so active tokens survive rotation until they expire (max 15 minutes).
- OWASP Dependency-Check: Maven profile `security` added. Run `mvn -Psecurity org.owasp:dependency-check-maven:check` before release (not run yet).
- Play recording: `POST /music/plays` (JWT required) inserts into `listening_history` (`trackId`, `secondsPlayed`), so the Scala analytics report has data.
- Plain Java and Micronaut modules do not have JWT or signed streams yet. Both now bind to `127.0.0.1` only. Treat them as development/reference modules. Production backend = `server-spring`.

## Ownership (section 15)

| Area | Owner | Evidence |
|------|-------|----------|
| Server / infrastructure | Server admin | Hardening script output, firewall export |
| Backend | Backend dev | Tests in `server-spring/src/test`, this repo |
| Database | DB admin | `scripts/db/roles.sql` run output |
| Android | Android dev | `saavan-android` commit, release build |
| DevSecOps / security | Security lead | `TESTING_RELEASE.md` checklist, backup test log |
