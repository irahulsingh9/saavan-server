# Zero-Cost Fixes (Implementation & Verification)

All items below use free tiers / existing infrastructure. Nothing here requires paid OpenAI credits, a paid CDN, or a domain name.

## 1. Server (Spring Boot on Render)

### Cold start, health checks, retry/timeout rules
- `GET /health` = liveness (`saavan-spring-ok`, 200 as soon as JVM is up, `Cache-Control: no-store`). Render health check uses this path so an idle free instance wakes cleanly.
- `GET /ready` = readiness (checks PostgreSQL via `SELECT 1`, returns `503 {"status":"not ready"}` during startup, `Cache-Control: no-store`).
- Dynamic API, auth, download-gate and site responses return `Cache-Control: no-store` (`WebConfig.java`), so cold-start state and OTP limits are never served stale from a browser or proxy cache.
- Website (`index.html`) uses `saavanFetch()`: 15s timeout + exponential backoff retries (600ms, 1200ms, 1800ms) on network errors and HTTP 502/503/504, with a visible "Server is waking up (free hosting can take ~30 seconds)" status; non-idempotent POSTs do not auto-retry.
- Deployment: the live Render service is triggered by a Deploy Hook (or Manual Deploy -> Deploy latest commit), not GitHub auto-deploy. After pushing `main`, trigger the hook and confirm `/health` and `/ready` before relying on the new build.
- Android (`AuthApi.kt`) uses 10s connect / 20s read timeouts + bounded exponential backoff for idempotent GETs, and refreshes the access token once on 401 (`SessionManager.kt`).

### API vs audio delivery separation
- Metadata/auth/API stays on the Spring JVM (`/music/tracks`, `/auth/*`, `/api/*`).
- Audio bytes are served through short-lived signed URLs (`/music/stream/{id}?expires=...&sig=...`) with HTTP Range (`206`, `Content-Range`, `416`) and `Cache-Control: public, max-age=3600, must-revalidate` so Cloudflare's free edge caches repeated range requests/replays instead of hitting the JVM every time.
- Static assets (`/assets/**`) get `public, max-age=3600`; the APK download (`/downloads/saavan-app.apk`) stays `no-store` behind the server-side unlock gate.
- For a larger catalog, move audio files out of the Render disk into free object storage (Cloudflare R2 free 10 GB / Backblaze B2 free 10 GB) or an S3-compatible bucket, keep `StreamUrlSigner` (or short-lived signed object URLs), and let the CDN cache audio at the edge. Do not store large audio in JVM heap or Git.

### OTP hardening
- `POST /auth/otp/request`: rate-limited by phone (5/10m), IP (30/10m), and `X-Device-Id` (10/10m), plus 60s per-phone resend cooldown.
- `POST /auth/otp/verify`: rate-limited by phone (10/10m), IP (60/10m), and device (20/10m); optional `requestId` binds the code to a specific request; 5-minute TTL; attempt counter incremented atomically before HMAC constant-time comparison; one-time atomic consumption blocks replay and concurrent-verify races.
- OTPs are HMAC-SHA256 hashed with a server-only key (`SAAVAN_OTP_HMAC_KEY`); plain OTPs are never stored. Phone numbers are masked in logs.

### Repo/config hygiene
- `.env.example` lists every env var (no real values); `.env`, `.env.local`, `keystore/`, `keystore.properties`, `local.properties` are gitignored.
- `scripts/run-local.ps1`, `scripts/run-local.sh`, `scripts/build.ps1`, `scripts/build.sh` provide reproducible local runs/builds.

## 2. Website / frontend (Render static resources)
- `index.html` is served from the same Render service (no extra hosting cost), with retry/status fallback during cold starts.
- Legal/metadata clarity: independent open-source project, not affiliated with commercial streaming services; host only original/indie/licensed/Creative Commons audio; copyright/takedown contact via GitHub.
- SEO: on-site meta tags, canonical, `robots.txt`, `sitemap.xml`, `site.webmanifest` (no paid SEO plugins). Submit the sitemap in Google Search Console for indexing; ranking cannot be guaranteed.

## 3. Android (Kotlin)
- `AuthApi.kt`: bounded timeouts, `X-Device-Id`, exponential backoff for idempotent GETs; `SessionManager.kt`: access-token refresh 60s before expiry + single 401 refresh/retry.
- `SecureTokenStore.kt`: AES-256-GCM with a non-exportable Android Keystore key and random IV per write; no hardcoded keys; tokens never logged; backup disabled.
- `PlaybackService.kt` + `TracksActivity.kt`: Media3 ExoPlayer with `SimpleCache` (64 MiB), `CacheDataSource` (Range + `FLAG_IGNORE_CACHE_ON_ERROR`), explicit HTTP timeouts and retry policy, and a foreground service notification with play/pause/stop controls so playback survives backgrounding and slow networks.
- Release config: R8 minify/shrink enabled; local release keystore gitignored; GitHub Actions verifies `apksigner` before publishing.
- Distribution: primary APK download from the website (`/downloads/saavan-app.apk`) with server-side unlock gate; GitHub Releases as zero-cost alternative; F-Droid recipe possible; Play Store only if the $25 fee and rights/branding are cleared.

## 4. Verification checklist

Run against a local server (PostgreSQL on `127.0.0.1:5432/saavan`, `SAAVAN_SMS_SHOW_OTP=true`):

```powershell
$env:SAAVAN_DB_URL='jdbc:postgresql://127.0.0.1:5432/saavan'
$env:SAAVAN_DB_USER='postgres'
$env:SAAVAN_DB_PASSWORD=''
$env:SAAVAN_JWT_KEY_DIR='./security-keys'
$env:SAAVAN_STREAM_SECRET='local-test-stream-secret'
$env:SAAVAN_OTP_HMAC_KEY='local-test-otp-hmac-secret'
$env:SAAVAN_ADMIN_KEY='local-test-admin-key'
$env:SAAVAN_SMS_SHOW_OTP='true'
$env:JAVA_HOME='C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot'
mvn -pl server-spring spring-boot:run
```

Then, in another terminal:

```powershell
powershell -ExecutionPolicy Bypass -File scripts/verify-otp-hardening.ps1
powershell -ExecutionPolicy Bypass -File scripts/verify-stream-and-cache.ps1
```

- `verify-otp-hardening.ps1` checks OTP request flood -> 429, verify brute force -> 429, successful verify -> replay blocked (409), and `Cache-Control: no-store` on auth endpoints.
- `verify-stream-and-cache.ps1` checks `/health`, `/ready`, cache headers, signed stream URL, HTTP Range `206`/`Content-Range`, and `416` on an invalid range.
- Secrets scan: `powershell -ExecutionPolicy Bypass -File scripts/verify-no-secrets.ps1` (working tree + full git history + APK strings).
- Android build: JDK 17, `.\gradlew.bat assembleDebug` and `.\gradlew.bat assembleRelease`; `apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk` (when signed).
