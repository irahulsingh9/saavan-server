# data-scala

Listening analytics for Saavan, written in Scala 3.10.1.

## What it does

Reads rows from `listening_history` joined with `tracks` in the PostgreSQL `saavan` database, then prints a JSON report:

- `totalPlays` - number of play events.
- `totalSeconds` - total seconds played.
- `uniqueListeners` - number of different phone numbers.
- `topTracks` - top 10 tracks by plays, then by seconds, then by title. Each has `trackId`, `title`, `artist`, `plays`, `totalSeconds`.
- `topArtists` - top 10 artists by plays, then by name. Each has `artist`, `plays`, `totalSeconds`.
- `dailyPlays` - plays and seconds for each day, oldest first. Each has `day`, `plays`, `totalSeconds`.

It uses only the Scala standard library, the PostgreSQL JDBC driver, and Java's built-in JSON-free output (a small hand-written JSON writer). No third-party Scala libraries.

## Database table

The table is defined in `../server-spring/src/main/resources/schema.sql`:

```sql
CREATE TABLE IF NOT EXISTS listening_history (
    id BIGSERIAL PRIMARY KEY,
    phone VARCHAR(20) NOT NULL,
    track_id BIGINT NOT NULL REFERENCES tracks(id),
    played_at TIMESTAMP NOT NULL DEFAULT NOW(),
    seconds_played INT NOT NULL DEFAULT 0
);
```

Start the Spring server once, or apply `schema.sql` with `psql`, to create the table.

## Connection settings

Read from environment variables, with local defaults:

- `SAAVAN_DB_URL` - default `jdbc:postgresql://127.0.0.1:5432/saavan`
- `SAAVAN_DB_USER` - default `postgres`
- `SAAVAN_DB_PASSWORD` - default `saavanpass`

## Run

Maven:

```
mvn -q -pl data-scala compile
```

Run the report (Gradle):

```
gradle :data-scala:run
```

Write the report to a file:

```
gradle :data-scala:run --args="--out build/listening-report.json"
```

If `--out` is not given, the JSON is printed to stdout.

## Test

```
mvn -pl data-scala test
gradle :data-scala:test
```

Tests cover analytics totals, rankings, day grouping, top limit, JSON output and escaping, and the database reader with mocked JDBC objects. They do not need a running database.

## Project layout

- `src/main/scala/com/saavan/data/model/Models.scala` - case classes for plays and report rows.
- `src/main/scala/com/saavan/data/analytics/Analytics.scala` - pure report calculation.
- `src/main/scala/com/saavan/data/db/PlayRepository.scala` - PostgreSQL reader.
- `src/main/scala/com/saavan/data/json/JsonWriter.scala` - JSON writer.
- `src/main/scala/com/saavan/data/Main.scala` - command-line entry point.
- `src/test/scala/...` - JUnit 5 tests.
