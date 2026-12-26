package com.saavan.server.spring.music;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PlayServiceTest {

    private static final String PHONE = "+919000000001";

    @Mock
    private JdbcTemplate jdbc;

    @Mock
    private TrackService tracks;

    private PlayService service;

    @BeforeEach
    void setUp() {
        service = new PlayService(jdbc, tracks);
    }

    private static Track sampleTrack() {
        return new Track(1L, "Morning Raag", "Saavan", "Demo Sessions", 2, "sample-1.wav");
    }

    @Test
    void recordsPlayForExistingTrack() {
        when(tracks.findTrack(1L)).thenReturn(Optional.of(sampleTrack()));
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class))).thenReturn(9L);

        Map<String, Object> result = service.recordPlay(PHONE, 1L, 2);

        assertEquals(Map.of("recorded", true, "playId", 9L), result);
        verify(jdbc).update(startsWith("INSERT INTO listening_history"), eq(PHONE), eq(1L), eq(2));
    }

    @Test
    void unknownTrackIsRejected() {
        when(tracks.findTrack(99L)).thenReturn(Optional.empty());

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
            () -> service.recordPlay(PHONE, 99L, 10));

        assertEquals("track not found", ex.getMessage());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void invalidSecondsAreRejected() {
        IllegalArgumentException negative = assertThrows(IllegalArgumentException.class,
            () -> service.recordPlay(PHONE, 1L, -1));
        IllegalArgumentException tooBig = assertThrows(IllegalArgumentException.class,
            () -> service.recordPlay(PHONE, 1L, 86401));

        assertEquals("invalid secondsPlayed", negative.getMessage());
        assertEquals("invalid secondsPlayed", tooBig.getMessage());
        verifyNoInteractions(jdbc);
    }
}
