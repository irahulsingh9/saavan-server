package com.saavan.server.spring.music;

import com.saavan.server.spring.security.StreamUrlSigner;
import com.saavan.server.spring.security.UnauthorizedException;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/music")
public class MusicController {

    private final TrackService tracks;
    private final StreamUrlSigner signer;
    private final PlayService plays;
    private final JdbcTemplate jdbc;

    public MusicController(TrackService tracks, StreamUrlSigner signer, PlayService plays, org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.tracks = tracks;
        this.signer = signer;
        this.plays = plays;
        this.jdbc = jdbc;
    }

    @PostMapping("/plays")
    public Map<String, Object> recordPlay(@RequestBody Map<String, Object> body, @AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) {
            throw new UnauthorizedException("authentication required");
        }
        Object rawTrack = body == null ? null : body.get("trackId");
        Object rawSeconds = body == null ? null : body.get("secondsPlayed");
        if (!(rawTrack instanceof Number) || !(rawSeconds instanceof Number)) {
            throw new IllegalArgumentException("trackId and secondsPlayed are required numbers");
        }
        long trackId = ((Number) rawTrack).longValue();
        int seconds = ((Number) rawSeconds).intValue();
        return plays.recordPlay(jwt.getSubject(), trackId, seconds);
    }

    @GetMapping("/tracks")
    public List<Map<String, Object>> listTracks() {
        return tracks.listTracks().stream().map(t -> {
            Map<String, Object> m = toJson(t);
            m.put("streamUrl", signedUrl(t.id()));
            return m;
        }).toList();
    }

    @GetMapping("/search")
    public List<Map<String, Object>> search(@RequestParam(name = "q", defaultValue = "") String query) {
        String pattern = "%" + query.toLowerCase() + "%";
        List<Track> results = jdbc.query(
            "SELECT id, title, artist, album, duration_seconds, file_name FROM tracks WHERE LOWER(title) LIKE ? OR LOWER(artist) LIKE ? OR LOWER(album) LIKE ?",
            (rs, rowNum) -> new Track(rs.getLong("id"), rs.getString("title"), rs.getString("artist"),
                rs.getString("album"), rs.getInt("duration_seconds"), rs.getString("file_name")),
            pattern, pattern, pattern);
        return results.stream().map(t -> {
            Map<String, Object> m = toJson(t);
            m.put("streamUrl", signedUrl(t.id()));
            return m;
        }).toList();
    }

    @GetMapping("/tracks/{id}/stream-url")
    public ResponseEntity<Map<String, Object>> streamUrlForTrack(@PathVariable("id") long id) {
        var track = tracks.findTrack(id);
        if (track.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("error", "track not found"));
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("trackId", id);
        body.put("url", signedUrl(id));
        body.put("expiresIn", StreamUrlSigner.DEFAULT_TTL_SECONDS);
        return ResponseEntity.ok(body);
    }

    @GetMapping("/stream/{id}")
    public ResponseEntity<Resource> stream(
            @PathVariable("id") long id,
            @RequestParam(name = "expires", required = false) Long expires,
            @RequestParam(name = "sig", required = false) String sig,
            @RequestHeader(value = HttpHeaders.RANGE, required = false) String rangeHeader) throws IOException {
        if (!signer.isValid(id, expires, sig)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(null);
        }
        var track = tracks.findTrack(id);
        if (track.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(null);
        }
        var file = tracks.mediaFile(track.get());
        if (!Files.isRegularFile(file)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(null);
        }

        long length = Files.size(file);
        MediaType mediaType = MediaType.parseMediaType("audio/wav");

        if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
            String spec = rangeHeader.substring("bytes=".length()).trim();
            int dash = spec.indexOf('-');
            if (dash > 0) {
                try {
                    long start = Long.parseLong(spec.substring(0, dash).trim());
                    String endPart = spec.substring(dash + 1).trim();
                    long end = endPart.isEmpty() ? length - 1 : Long.parseLong(endPart);
                    if (start < 0 || end < start || start >= length) {
                        return ResponseEntity.status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
                            .header(HttpHeaders.CONTENT_RANGE, "bytes */" + length)
                            .build();
                    }
                    end = Math.min(end, length - 1);
                    long chunk = end - start + 1;
                    InputStream in = Files.newInputStream(file);
                    long skipped = in.skip(start);
                    if (skipped < start) {
                        in.close();
                        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
                    }
                    InputStreamResource body = new InputStreamResource(new java.io.FilterInputStream(in) {
                        private long remaining = chunk;
                        @Override
                        public int read() throws IOException {
                            if (remaining <= 0) return -1;
                            int b = super.read();
                            if (b >= 0) remaining--;
                            return b;
                        }
                        @Override
                        public int read(byte[] b, int off, int len) throws IOException {
                            if (remaining <= 0) return -1;
                            int n = super.read(b, off, (int) Math.min(len, remaining));
                            if (n > 0) remaining -= n;
                            return n;
                        }
                    });
                    return ResponseEntity.status(HttpStatus.PARTIAL_CONTENT)
                        .contentType(mediaType)
                        .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                        .header(HttpHeaders.CACHE_CONTROL, "public, max-age=3600, must-revalidate")
                        .header(HttpHeaders.CONTENT_RANGE, "bytes " + start + "-" + end + "/" + length)
                        .contentLength(chunk)
                        .body(body);
                } catch (NumberFormatException ignored) {
                    // Fall through to full response for malformed range.
                }
            }
        }

        return ResponseEntity.ok()
            .contentType(mediaType)
            .header(HttpHeaders.ACCEPT_RANGES, "bytes")
            .header(HttpHeaders.CACHE_CONTROL, "public, max-age=3600, must-revalidate")
            .contentLength(length)
            .body(new FileSystemResource(file));
    }

    private String signedUrl(long id) {
        long expires = Instant.now().getEpochSecond() + StreamUrlSigner.DEFAULT_TTL_SECONDS;
        String sig = signer.sign(id, expires);
        return ServletUriComponentsBuilder.fromCurrentContextPath()
            .path("/music/stream/{id}")
            .queryParam("expires", expires)
            .queryParam("sig", sig)
            .buildAndExpand(id)
            .toUriString();
    }

    private Map<String, Object> toJson(Track t) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", t.id());
        m.put("title", t.title());
        m.put("artist", t.artist());
        m.put("album", t.album());
        m.put("durationSeconds", t.durationSeconds());
        return m;
    }
}
