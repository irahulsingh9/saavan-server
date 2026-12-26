package com.saavan.server.spring.music;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class PlaylistService {

    private final JdbcTemplate jdbc;
    private final TrackService tracks;

    public PlaylistService(JdbcTemplate jdbc, TrackService tracks) {
        this.jdbc = jdbc;
        this.tracks = tracks;
    }

    public List<Map<String, Object>> listPlaylists(String phone) {
        List<Map<String, Object>> playlists = jdbc.queryForList(
            "SELECT id, name, created_at FROM playlists WHERE phone = ? ORDER BY created_at DESC", phone);
        for (Map<String, Object> p : playlists) {
            long pid = ((Number) p.get("id")).longValue();
            List<Map<String, Object>> trackRows = jdbc.queryForList(
                "SELECT pt.track_id FROM playlist_tracks pt WHERE pt.playlist_id = ? ORDER BY pt.added_at", pid);
            List<Long> trackIds = trackRows.stream().map(r -> ((Number) r.get("track_id")).longValue()).toList();
            p.put("trackIds", trackIds);
            p.put("trackCount", trackIds.size());
        }
        return playlists;
    }

    public Map<String, Object> createPlaylist(String phone, String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name is required");
        }
        if (name.length() > 120) {
            throw new IllegalArgumentException("name too long");
        }
        Long id = jdbc.queryForObject(
            "INSERT INTO playlists (phone, name) VALUES (?,?) RETURNING id",
            Long.class, phone, name.trim());
        return Map.of("id", id, "name", name.trim(), "created", true);
    }

    public Map<String, Object> addTrack(String phone, long playlistId, long trackId) {
        // Verify ownership
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT id FROM playlists WHERE id = ? AND phone = ?", playlistId, phone);
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("playlist not found");
        }
        if (tracks.findTrack(trackId).isEmpty()) {
            throw new IllegalArgumentException("track not found");
        }
        jdbc.update(
            "INSERT INTO playlist_tracks (playlist_id, track_id) VALUES (?,?) ON CONFLICT DO NOTHING",
            playlistId, trackId);
        return Map.of("added", true);
    }

    public Map<String, Object> removeTrack(String phone, long playlistId, long trackId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT id FROM playlists WHERE id = ? AND phone = ?", playlistId, phone);
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("playlist not found");
        }
        jdbc.update("DELETE FROM playlist_tracks WHERE playlist_id = ? AND track_id = ?", playlistId, trackId);
        return Map.of("removed", true);
    }

    public Map<String, Object> deletePlaylist(String phone, long playlistId) {
        int deleted = jdbc.update("DELETE FROM playlists WHERE id = ? AND phone = ?", playlistId, phone);
        if (deleted == 0) {
            throw new IllegalArgumentException("playlist not found");
        }
        return Map.of("deleted", true);
    }
}
