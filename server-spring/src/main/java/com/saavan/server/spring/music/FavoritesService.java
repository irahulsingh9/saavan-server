package com.saavan.server.spring.music;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class FavoritesService {

    private final JdbcTemplate jdbc;
    private final TrackService tracks;

    public FavoritesService(JdbcTemplate jdbc, TrackService tracks) {
        this.jdbc = jdbc;
        this.tracks = tracks;
    }

    public List<Map<String, Object>> listFavorites(String phone) {
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT t.id, t.title, t.artist, t.album, t.duration_seconds " +
            "FROM listening_history lh JOIN tracks t ON t.id = lh.track_id " +
            "WHERE lh.phone = ? AND lh.seconds_played > 0 " +
            "GROUP BY t.id, t.title, t.artist, t.album, t.duration_seconds " +
            "ORDER BY MAX(lh.played_at) DESC LIMIT 50", phone);
        // Also include downloads as favorites
        List<Map<String, Object>> favs = jdbc.queryForList(
            "SELECT t.id, t.title, t.artist, t.album, t.duration_seconds " +
            "FROM downloads d JOIN tracks t ON t.id = d.track_id " +
            "WHERE d.phone = ? ORDER BY d.created_at DESC", phone);
        Set<Long> seen = new HashSet<>();
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> r : favs) {
            long id = ((Number) r.get("id")).longValue();
            if (seen.add(id)) result.add(r);
        }
        for (Map<String, Object> r : rows) {
            long id = ((Number) r.get("id")).longValue();
            if (seen.add(id)) result.add(r);
        }
        return result;
    }

    public Map<String, Object> addFavorite(String phone, long trackId) {
        if (tracks.findTrack(trackId).isEmpty()) {
            throw new IllegalArgumentException("track not found");
        }
        jdbc.update(
            "INSERT INTO downloads (phone, track_id) VALUES (?,?) ON CONFLICT (phone, track_id) DO NOTHING",
            phone, trackId);
        return Map.of("added", true);
    }

    public Map<String, Object> removeFavorite(String phone, long trackId) {
        jdbc.update("DELETE FROM downloads WHERE phone = ? AND track_id = ?", phone, trackId);
        return Map.of("removed", true);
    }
}
