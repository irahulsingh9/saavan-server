package com.saavan.server.spring.music;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
public class PlayService {

    private static final int MAX_SECONDS_PLAYED = 86400;

    private final JdbcTemplate jdbc;
    private final TrackService tracks;

    public PlayService(JdbcTemplate jdbc, TrackService tracks) {
        this.jdbc = jdbc;
        this.tracks = tracks;
    }

    public Map<String, Object> recordPlay(String phone, long trackId, int secondsPlayed) {
        if (secondsPlayed < 0 || secondsPlayed > MAX_SECONDS_PLAYED) {
            throw new IllegalArgumentException("invalid secondsPlayed");
        }
        if (tracks.findTrack(trackId).isEmpty()) {
            throw new IllegalArgumentException("track not found");
        }
        Long id = jdbc.queryForObject(
            "INSERT INTO listening_history (phone, track_id, seconds_played) VALUES (?,?,?) RETURNING id",
            Long.class, phone, trackId, secondsPlayed);
        return Map.of("recorded", true, "playId", id);
    }
}
