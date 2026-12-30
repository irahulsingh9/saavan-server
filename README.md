# Saavan Server

Open-source personal music server (Java/Spring Boot). Part of the Saavan music platform.

License: MIT (see `LICENSE`). Production/security notes: `SECURITY.md` and `docs/security/`.

## Live
- Website/server: https://saavan-server.onrender.com
- Health (liveness, never cached): `GET /health` → `saavan-spring-ok`
- Readiness (DB, never cached): `GET /ready` → 200 when DB reachable, 503 when not ready

## Modules
- `server-spring` - Spring Boot REST server (**production**).
- `server-plain` - Plain Java HttpServer (no framework).
- `server-micronaut` - Micronaut REST server.
- `data-scala` - Listening analytics (Scala 3).
- `core-cpp` / `data-python` - planned.

## Quick start (local)
1. Install Java 17+ and Maven.
2. Create PostgreSQL DB `saavan`.
3. Copy env template and set values (never commit real secrets):
   - Windows PowerShell: `Copy-Item .env.example .env`
   - Linux/macOS: `cp .env.example .env`
4. Run:
   - Windows: `powershell -ExecutionPolicy Bypass -File scripts/run-local.ps1`
   - Linux/macOS: `bash scripts/run-local.sh`

Build jar:
- Windows: `powershell -ExecutionPolicy Bypass -File scripts/build.ps1`
- Linux/macOS: `bash scripts/build.sh`
- Manual: `mvn -pl server-spring -DskipTests package`

## Required env vars (production)
Set these in Render/host env (not in git):
- `SAAVAN_DB_URL` or `SAAVAN_DB_HOST/PORT/NAME/USER/PASSWORD`
- `SAAVAN_DB_USER`, `SAAVAN_DB_PASSWORD`
- `SAAVAN_JWT_KEY_DIR` (writable path; Render uses `/tmp/saavan-keys`)
- `SAAVAN_STREAM_SECRET` (long random)
- `SAAVAN_OTP_HMAC_KEY` (long random)
- `SAAVAN_ADMIN_KEY` (long random; admin dashboard)
- `SAAVAN_TRUST_PROXY=true` behind Render/reverse proxy

Optional:
- `SAAVAN_MEDIA_DIR` (default `media` / Render `/tmp/saavan-media`)
- `SAAVAN_SMS_SHOW_OTP=false` (keep false in prod)
- `SAAVAN_APK_UNLOCK_AT` (download gate, ISO datetime)

### AI assistant (free tier)
Assistant endpoint: `POST /api/assistant/chat`.
Use a free provider key in env only (no paid credits required):
- Groq (OpenAI-compatible): `SAAVAN_AI_URL=https://api.groq.com/openai/v1/chat/completions`, `SAAVAN_AI_MODEL=openai/gpt-oss-20b`, `SAAVAN_AI_API_KEY=<groq key>`
- Google AI Studio/Gemini: `SAAVAN_AI_URL=https://generativelanguage.googleapis.com/v1beta/openai/chat/completions`, `SAAVAN_AI_MODEL=gemini-3.5-flash-lite`, `SAAVAN_AI_API_KEY=<ai studio key>`

## API (main)
- `POST /auth/otp/request` body: `{"phone":"+91..."}` (rate-limited by phone+IP+device)
- `POST /auth/otp/verify` body: `{"phone":"+91...","otp":"123456","requestId":123}` (requestId optional for older clients; OTP is one-time + TTL + attempt-limited)
- `POST /auth/token/refresh` / `POST /auth/logout`
- `GET /music/tracks`, `GET /music/tracks/{id}/stream-url`
- `GET /music/stream/{id}?expires=...&sig=...` (signed, supports HTTP Range `206`)
- `GET /api/download/status`, `GET /downloads/saavan-app.apk` (server-side time gate)
- `GET /admin/` (admin dashboard; requires `SAAVAN_ADMIN_KEY`)

## Security notes
- No real secrets in git. Use `.env.example` as template.
- OTPs are HMAC-hashed, short-lived, one-time, attempt-limited; verify/request endpoints are rate-limited.
- JWT/stream/admin secrets must come from env.
- Admin dashboard is privacy-safe (no OTP/password/token/personal device data).

## Deploy (Render)
Repo includes `Dockerfile` and `render.yaml`. Render gives a permanent HTTPS URL. Set env vars in Render dashboard (especially DB, secrets, admin key, AI key; never commit them). Free instances may sleep when idle (cold start).

The live service (`srv-dcnlptm8bjmc73fso4o0`) currently uses a **Deploy Hook** rather than GitHub auto-deploy: after pushing `main`, trigger the deploy hook or use **Manual Deploy -> Deploy latest commit** in the Render dashboard and wait ~2 minutes for the build to finish. A `render.yaml` blueprint deployment can use GitHub auto-deploy instead.

## Admin dashboard
- Dashboard: `/admin/` (protected by `SAAVAN_ADMIN_KEY`).
- Details: `server-spring/ADMIN_DASHBOARD.md`.

## Zero-cost fixes & verification
- Full implementation notes (cold-start retries, API/audio separation, OTP hardening, website fallback/legal, Android playback cache, distribution): `docs/ZERO_COST_FIXES.md`.
- Reproducible checks (run against the local server described in the doc):
  - `powershell -ExecutionPolicy Bypass -File scripts/verify-otp-hardening.ps1 [-Otp 123456]`
  - `powershell -ExecutionPolicy Bypass -File scripts/verify-stream-and-cache.ps1`
  - `powershell -ExecutionPolicy Bypass -File scripts/verify-no-secrets.ps1 [-ApkPath path\to\app.apk]`
- Build Android release: JDK 17, `.\gradlew.bat assembleRelease` in `../saavan-android`; sign with the gitignored `keystore.properties`; `apksigner verify --print-certs` before publishing the website APK.
