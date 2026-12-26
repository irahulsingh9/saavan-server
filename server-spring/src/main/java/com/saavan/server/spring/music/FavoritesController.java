package com.saavan.server.spring.music;

import com.saavan.server.spring.security.UnauthorizedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/music/favorites")
public class FavoritesController {

    private final FavoritesService service;

    public FavoritesController(FavoritesService service) {
        this.service = service;
    }

    @GetMapping
    public List<Map<String, Object>> list(@AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) throw new UnauthorizedException("authentication required");
        return service.listFavorites(jwt.getSubject());
    }

    @PostMapping("/{trackId}")
    public Map<String, Object> add(@PathVariable("trackId") long trackId, @AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) throw new UnauthorizedException("authentication required");
        return service.addFavorite(jwt.getSubject(), trackId);
    }

    @DeleteMapping("/{trackId}")
    public Map<String, Object> remove(@PathVariable("trackId") long trackId, @AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) throw new UnauthorizedException("authentication required");
        return service.removeFavorite(jwt.getSubject(), trackId);
    }
}
