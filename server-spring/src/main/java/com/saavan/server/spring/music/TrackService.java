package com.saavan.server.spring.music;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

@Service
public class TrackService {

    private static final Logger log = LoggerFactory.getLogger(TrackService.class);
    private static final int SAMPLE_RATE = 22050;
    private static final int SAMPLE_SECONDS = 2;

    private final JdbcTemplate jdbc;
    private final Path mediaDir;

    public TrackService(JdbcTemplate jdbc, @Value("${saavan.media.dir:media}") String mediaDir) {
        this.jdbc = jdbc;
        this.mediaDir = Path.of(mediaDir).toAbsolutePath().normalize();
    }

    @PostConstruct
    void initSampleMedia() {
        try {
            Files.createDirectories(mediaDir);
        } catch (IOException e) {
            log.warn("Could not create media dir {}: {}", mediaDir, e.getMessage());
            return;
        }
        for (Track t : listTracks()) {
            Path file = mediaFile(t);
            if (!Files.isRegularFile(file)) {
                try {
                    generateTone(file, 220 + (t.id() % 5) * 110);
                    log.info("Generated sample audio {}", file);
                } catch (IOException e) {
                    log.warn("Could not generate sample audio {}: {}", file, e.getMessage());
                }
            }
        }
    }

    public List<Track> listTracks() {
        return jdbc.query(
            "SELECT id, title, artist, album, duration_seconds, file_name FROM tracks ORDER BY id",
            (rs, i) -> new Track(
                rs.getLong("id"),
                rs.getString("title"),
                rs.getString("artist"),
                rs.getString("album"),
                rs.getInt("duration_seconds"),
                rs.getString("file_name")));
    }

    public Optional<Track> findTrack(long id) {
        List<Track> rows = jdbc.query(
            "SELECT id, title, artist, album, duration_seconds, file_name FROM tracks WHERE id = ?",
            (rs, i) -> new Track(
                rs.getLong("id"),
                rs.getString("title"),
                rs.getString("artist"),
                rs.getString("album"),
                rs.getInt("duration_seconds"),
                rs.getString("file_name")),
            id);
        return rows.stream().findFirst();
    }

    public Path mediaFile(Track track) {
        Path file = mediaDir.resolve(track.fileName()).normalize();
        if (!file.startsWith(mediaDir)) {
            throw new IllegalArgumentException("invalid track file");
        }
        return file;
    }

    // Writes a small 8-bit mono PCM WAV tone so the stream endpoint has real bytes to serve.
    private void generateTone(Path file, double freq) throws IOException {
        int samples = SAMPLE_RATE * SAMPLE_SECONDS;
        ByteBuffer buf = ByteBuffer.allocate(44 + samples).order(ByteOrder.LITTLE_ENDIAN);
        buf.put("RIFF".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(36 + samples);
        buf.put("WAVE".getBytes(StandardCharsets.US_ASCII));
        buf.put("fmt ".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(16);
        buf.putShort((short) 1);          // PCM
        buf.putShort((short) 1);          // mono
        buf.putInt(SAMPLE_RATE);
        buf.putInt(SAMPLE_RATE);          // byte rate (8-bit mono)
        buf.putShort((short) 1);          // block align
        buf.putShort((short) 8);          // bits per sample
        buf.put("data".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(samples);
        for (int i = 0; i < samples; i++) {
            double envelope = Math.exp(-3.0 * i / samples);
            double value = Math.sin(2.0 * Math.PI * freq * i / SAMPLE_RATE) * 60.0 * envelope;
            buf.put((byte) Math.round(value));
        }
        Files.createDirectories(file.getParent());
        Files.write(file, buf.array());
    }
}
