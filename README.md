# Saavan Server

Open-source personal music server. Java-based. Part of the Saavan advanced music platform.

## Modules

- `server-spring` - Spring Boot REST server.
- `server-plain` - Plain Java HttpServer (no framework).
- `server-micronaut` - Micronaut REST server.
- `core-cpp` - Shared C++ core (audio/processing). Planned.
- `data-python` - Data pipelines (Python). Planned.
- `data-scala` - Data analytics (Scala). Planned.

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

