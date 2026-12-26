package com.saavan.server.spring.music;

import com.saavan.server.spring.security.UnauthorizedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/music/playlists")
public class PlaylistController {

    private final PlaylistService service;

    public PlaylistController(PlaylistService service) {
        this.service = service;
    }

    @GetMapping
    public List<Map<String, Object>> list(@AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) throw new UnauthorizedException("authentication required");
        return service.listPlaylists(jwt.getSubject());
    }

    @PostMapping
    public Map<String, Object> create(@RequestBody Map<String, String> body, @AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) throw new UnauthorizedException("authentication required");
        String name = body == null ? null : body.get("name");
        return service.createPlaylist(jwt.getSubject(), name);
    }

    @PostMapping("/{id}/tracks")
    public Map<String, Object> addTrack(@PathVariable("id") long id, @RequestBody Map<String, Object> body,
                                        @AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) throw new UnauthorizedException("authentication required");
        Object raw = body == null ? null : body.get("trackId");
        if (!(raw instanceof Number)) throw new IllegalArgumentException("trackId required");
        return service.addTrack(jwt.getSubject(), id, ((Number) raw).longValue());
    }

    @DeleteMapping("/{id}/tracks/{trackId}")
    public Map<String, Object> removeTrack(@PathVariable("id") long id, @PathVariable("trackId") long trackId,
                                           @AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) throw new UnauthorizedException("authentication required");
        return service.removeTrack(jwt.getSubject(), id, trackId);
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> delete(@PathVariable("id") long id, @AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) throw new UnauthorizedException("authentication required");
        return service.deletePlaylist(jwt.getSubject(), id);
    }
}
