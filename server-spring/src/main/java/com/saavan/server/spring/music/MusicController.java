package com.saavan.server.spring.music;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/music")
public class MusicController {

    private final TrackService tracks;

    public MusicController(TrackService tracks) {
        this.tracks = tracks;
    }

    @GetMapping("/tracks")
    public List<Map<String, Object>> listTracks() {
        return tracks.listTracks().stream().map(t -> {
            Map<String, Object> m = toJson(t);
            m.put("streamUrl", streamUrl(t.id()));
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
        body.put("url", streamUrl(id));
        body.put("expiresIn", 3600);
        return ResponseEntity.ok(body);
    }

    @GetMapping("/stream/{id}")
    public ResponseEntity<Resource> stream(@PathVariable("id") long id) {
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
            .body(new FileSystemResource(file));
    }

    private String streamUrl(long id) {
        return ServletUriComponentsBuilder.fromCurrentContextPath()
            .path("/music/stream/{id}")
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
