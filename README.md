# Saavan Server

Open-source personal music server. Java-based. Part of the Saavan advanced music platform.

License: MIT (see `LICENSE`). Anyone can self-host, change and share it. Production setup guide: `SECURITY.md` and `docs/security/`.

## Modules

- `server-spring` - Spring Boot REST server.
- `server-plain` - Plain Java HttpServer (no framework).
- `server-micronaut` - Micronaut REST server.
- `core-cpp` - Shared C++ core (audio/processing). Planned.
- `data-python` - Data pipelines (Python). Planned.
- `data-scala` - Listening analytics in Scala 3. Reads `listening_history` and prints a JSON report. See `data-scala/README.md`.

## Build

Gradle (root): `./gradlew build`
Maven (root): `mvn -q -pl . install`

No build tools installed locally yet; this is the skeleton.

## OTP auth (phone + OTP)

Endpoints (all three modules):
- POST /auth/otp/request  body: {"phone":"..."}
- POST /auth/otp/verify    body: {"phone":"...","otp":"123456"}

Storage: PostgreSQL (localhost:5432/saavan, user postgres).
SMS: pluggable sender. Default console (OTP printed to stdout). Set -Dsms.provider=smpp for self-hosted SMPP (configure -Dsmpp.host, -Dsmpp.port, -Dsmpp.systemId, -Dsmpp.password, -Dsmpp.sourceAddr). No third-party gateway dependency.

## Music endpoints (Spring Boot module, port 8081)

- GET /health - returns `saavan-spring-ok`.
- GET /ready - pings PostgreSQL, 200 or 503.
- GET /music/tracks - lists tracks from the `tracks` table, with a `streamUrl` for each.
- GET /music/tracks/{id}/stream-url - returns `{trackId, url, expiresIn}`. 404 if the track does not exist.
- GET /music/stream/{id} - streams the audio file with `Accept-Ranges: bytes`. Supports Range requests (206).

The table is seeded with 3 demo tracks. On startup, the server writes small WAV tone files into the `media/` folder (`saavan.media.dir`) if they are missing. Real tracks can be added by inserting rows with a matching `file_name` in that folder.

## Free public HTTPS link (no domain, no account)

For phones on mobile data, without a domain, run the free Cloudflare quick tunnel on the server PC:

Daily one-command start (starts the server in a new window and then the tunnel):

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/run/start-saavan.ps1
```

Tunnel only (server already running):

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/run/start-free-tunnel.ps1
```

It downloads `cloudflared.exe` once into `%USERPROFILE%\tools\cloudflared`, opens a tunnel to `http://127.0.0.1:8081` and prints a `https://....trycloudflare.com` link. Paste that link into the Saavan app's Server link box. Keep the window open while using the app. The link changes when the script restarts.

## Permanent free public link (Render, connected to GitHub)

The repo has `Dockerfile` and `render.yaml` for Render. Render gives a permanent HTTPS link like `https://saavan-server.onrender.com`, builds from this GitHub repo on every push, and needs no credit card.

One-click deploy (sign in with GitHub): https://render.com/deploy?repo=https://github.com/irahulsingh9/saavan-server

Render free plan limits:
- The web service sleeps after 15 minutes without traffic and wakes in about 1 minute.
- The free PostgreSQL database expires 30 days after creation. Create a new free database and update `SAAVAN_DB_HOST`, `SAAVAN_DB_PORT`, `SAAVAN_DB_NAME`, `SAAVAN_DB_USER`, `SAAVAN_DB_PASSWORD` to keep the data (or use another PostgreSQL host).
- Server files in `/tmp` are lost on restart. JWT keys and demo audio files are created again at startup; users login again after a restart.
- OTP SMS: the default console sender prints the OTP only in the Render logs (`SAAVAN_SMS_SHOW_OTP=false` hides the digits). Ordinary users cannot read it. A real SMS sender is needed before public users can login.

After deploy, put the `https://....onrender.com` link into `app-config.json` in the `saavan-android` repo so the app shows it to all users.


## Description

Saavan Music is a free, open-source, self-hosted music platform. You run the server on your own computer or host, and the Android app plays music from it. No third-party auth, no paid domain, no vendor lock-in. The server is written in Java (Spring Boot, plain Java, Micronaut variants) with PostgreSQL for storage and Scala for analytics.

Permanent public link for all users: https://saavan-server.onrender.com

## Features

Live now:
- Phone + OTP login (self-hosted OTP, no third-party SMS gateway).
- JWT access tokens (15 min) with automatic refresh and token-family revocation on logout.
- Music track list and audio streaming with HTTP Range support (206).
- Signed stream URLs and HMAC-based OTP.
- PostgreSQL storage with Flyway migrations.
- Scala 3 analytics report over listening history.
- Free Cloudflare quick tunnel and permanent Render hosting (no domain needed).
- Android app: encrypted token storage (AES-256-GCM, Android Keystore), server link box, About dialog.

Coming soon:
- Full player (play/pause/seek/queue).
- Library, playlists, search.
- Download for offline playback.
- Real SMS sender for public users (needs your own gateway account).
- C++ audio core and Python data pipelines.

## FAQ

Q: Do I need a domain?
A: No. Use the free Cloudflare quick tunnel or the free Render link.

Q: Is it free?
A: Yes. The code is open source and self-hosted. Hosting can be free on Render.

Q: Where do users get the app?
A: From the GitHub Releases page of the Android repo (APK). Install unknown apps must be allowed.

Q: How do users set the server link?
A: The app reads a shared default from a public config file on first run. Users can also type their own link in the Server link box.

Q: Is my data sent to any third party?
A: No. Everything runs on your own server and database.

Q: Which licenses apply?
A: The project ships multiple open-source licenses under the licenses/ folder. The primary license is MIT.

## Developer

Developer: Rahul Singh
GitHub: https://github.com/irahulsingh9

## Licenses

This repository includes the following open-source licenses under licenses/:
AGPL-3.0, Apache-2.0, BSD-2-Clause, BSD-3-Clause, BSL-1.0, CC0-1.0, EPL-2.0, GPL-2.0, GPL-3.0, LGPL-2.1, LGPL-3.0, MIT, MPL-2.0, Unlicense.

All licenses are primary: you may choose any one of them (see LICENSE and licenses/).

## Admin dashboard
- Dashboard: /admin/ (protected by SAAVAN_ADMIN_KEY).
- Setup/usage: see server-spring/ADMIN_DASHBOARD.md.

