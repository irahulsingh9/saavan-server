# Saavan Music - Security Plan Status

Master matrix for the 17-section security plan. Status meanings:

- **Done in code**: implemented in the repo and tested here.
- **Script ready**: runbook or script is in the repo, but it must be run on the real server or network by an administrator.
- **Manual / external**: depends on the physical server, ISP or third-party account; cannot be done in this repo.

| # | Section | Status | Where / evidence |
|---|---------|--------|------------------|
| 1 | Project objective | Defined | This folder, `SECURITY_STATUS.md` |
| 2 | Windows Server infrastructure | Script ready + manual | `scripts/windows/harden-server.ps1`, checklist in `OPERATIONS.md` |
| 3 | Network architecture | Manual + config snippets | `OPERATIONS.md` (network), `scripts/db/pg_hba.conf.example` |
| 4 | Java backend security | Done in code (partial) | Spring Security + RS256 JWT, refresh rotation, input checks, rate limits, audit logs, Flyway, size limits. See "Backend notes" |
| 5 | Self-hosted OTP security | Done in code | `OtpService`, `AuthController`, `ConsoleSmsSender`; tests in `server-spring/src/test` |
| 6 | PostgreSQL security | Script ready + partial | `scripts/db/roles.sql` (tested locally), `pg_hba.conf.example`, `postgresql.conf.example` |
| 7 | Android application security | Done in code | `saavan-android` (secure storage, no cleartext in release, R8, signing config) |
| 8 | Music storage and streaming | Done in code | JWT-protected track list, HMAC signed 5-minute stream URLs, 403 on unsigned/tampered |
| 9 | WAF, DDoS, network attacks | Manual / external | `OPERATIONS.md`; ISP DDoS is external |
| 10 | Security monitoring and alerting | Manual + audit log | `audit_logs` table, `OPERATIONS.md` |
| 11 | Backup and disaster recovery | Script ready + manual | `scripts/backup/backup-db.ps1`, `restore-db.ps1`, `OPERATIONS.md` |
| 12 | Security testing | Partial | Unit/HTTP tests run; penetration test and OWASP ZAP are manual (`TESTING_RELEASE.md`) |
| 13 | Development and deployment security | Partial | Env secrets, `.gitignore`, docs; CI scanning is manual |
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
- JWT key rotation: keys are files and `kid` is set, but automatic multi-key overlap is not built. Rotation = replace key files and restart (old access tokens become invalid within 15 minutes).
- OWASP Dependency-Check: not wired into the build yet.
- Plain Java and Micronaut modules do not have JWT or signed streams yet. Treat them as development/reference modules and do not expose them publicly. Production backend = `server-spring`.

## Ownership (section 15)

| Area | Owner | Evidence |
|------|-------|----------|
| Server / infrastructure | Server admin | Hardening script output, firewall export |
| Backend | Backend dev | Tests in `server-spring/src/test`, this repo |
| Database | DB admin | `scripts/db/roles.sql` run output |
| Android | Android dev | `saavan-android` commit, release build |
| DevSecOps / security | Security lead | `TESTING_RELEASE.md` checklist, backup test log |
