package com.saavan.server.spring.music;

import com.saavan.server.spring.security.StreamUrlSigner;
import com.saavan.server.spring.security.UnauthorizedException;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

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

    public MusicController(TrackService tracks, StreamUrlSigner signer, PlayService plays) {
        this.tracks = tracks;
        this.signer = signer;
        this.plays = plays;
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
            @RequestParam(name = "sig", required = false) String sig) {
        if (!signer.isValid(id, expires, sig)) {
            return ResponseEntity.status(403).body(null);
        }
        var track = tracks.findTrack(id);
        if (track.isEmpty()) {
            return ResponseEntity.status(404).body(null);
        }
        var file = tracks.mediaFile(track.get());
        if (!Files.isRegularFile(file)) {
            return ResponseEntity.status(404).body(null);
        }
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType("audio/wav"))
            .header(HttpHeaders.ACCEPT_RANGES, "bytes")
            .header(HttpHeaders.CACHE_CONTROL, "no-store")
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
