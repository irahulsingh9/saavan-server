# Saavan Admin Dashboard

## Access
- URL: `/admin/` (same server)
- Protected by `SAAVAN_ADMIN_KEY` (sent as `X-Admin-Key` header by the dashboard UI).

## Setup (local/dev)
1. Set env var before starting server:
   - PowerShell: `$env:SAAVAN_ADMIN_KEY="your-strong-secret"`
2. Start server (Spring profile as you normally use).
3. Open: `http://localhost:8081/admin/`
4. Enter the same key and click **Unlock dashboard**.

## Setup (Render / production)
1. Render service -> Environment -> add:
   - `SAAVAN_ADMIN_KEY` = a long random secret
2. Redeploy/restart service.
3. Open: `https://saavan-server.onrender.com/admin/`
4. Enter the key.

## What it shows (privacy-safe)
- Total/active users
- Login counts (24h / 30d / 365d)
- App opens (24h / 30d / 365d) *(needs client event reporting via `POST /api/app/events`)*
- Login method (currently phone OTP; Google/Facebook will appear when added)
- User phone number (already used for login)
- Playlists and downloaded tracks counts/data

## What it does NOT collect
- No passwords
- No OTP codes
- No auth tokens
- No contacts/photos/location or other personal device data

## Notes
- Existing users' old logins before this update may not appear in charts until they login again.
- App opens are recorded when a client calls `POST /api/app/events` after login/session. No client app is included in this repository.
