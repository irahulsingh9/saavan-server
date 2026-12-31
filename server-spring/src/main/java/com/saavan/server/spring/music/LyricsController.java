package com.saavan.server.spring.music;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Server-side lyrics API with multi-source fallback:
 *  1. LRCLIB exact get (synced LRC)
 *  2. LRCLIB search (first synced match)
 *  3. lyrics.ovh (plain text)
 * The Android app calls this as a third fallback when direct sources fail.
 */
@RestController
@RequestMapping("/api/lyrics")
public class LyricsController {

    private static final Logger log = LoggerFactory.getLogger(LyricsController.class);

    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(6))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build();

    public LyricsController(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @GetMapping
    public Map<String, Object> lyrics(@RequestParam(name = "title", required = false, defaultValue = "") String title,
                                      @RequestParam(name = "artist", required = false, defaultValue = "") String artist,
                                      @RequestParam(name = "album", required = false, defaultValue = "") String album,
                                      @RequestParam(name = "duration", required = false) Integer duration) {
        if (title.isBlank()) throw new IllegalArgumentException("title is required");
        String t = title.trim();
        String a = artist == null ? "" : artist.trim();
        String synced = null;
        String plain = null;
        String source = null;

        // 1. LRCLIB exact get
        String getUrl = "https://lrclib.net/api/get?artist_name=" + enc(a)
            + "&track_name=" + enc(t)
            + (album.isBlank() ? "" : "&album_name=" + enc(album))
            + (duration != null && duration > 0 ? "&duration=" + duration : "");
        JsonNode hit = fetchJson(getUrl);
        if (hit != null) {
            if (hit.hasNonNull("syncedLyrics") && !hit.get("syncedLyrics").asText("").isBlank()) {
                synced = hit.get("syncedLyrics").asText();
                source = "lrclib-get";
            }
            if (hit.hasNonNull("plainLyrics") && !hit.get("plainLyrics").asText("").isBlank()) {
                plain = hit.get("plainLyrics").asText();
            }
        }

        // 2. LRCLIB search
        if (synced == null) {
            String searchUrl = "https://lrclib.net/api/search?track_name=" + enc(t)
                + (a.isBlank() ? "" : "&artist_name=" + enc(a));
            JsonNode list = fetchJson(searchUrl);
            if (list != null && list.isArray()) {
                for (JsonNode n : list) {
                    if (!n.hasNonNull("syncedLyrics") || n.get("syncedLyrics").asText("").isBlank()) continue;
                    synced = n.get("syncedLyrics").asText();
                    source = "lrclib-search";
                    if (plain == null && n.hasNonNull("plainLyrics")) plain = n.get("plainLyrics").asText();
                    break;
                }
                if (synced == null && plain == null && !list.isEmpty()) {
                    JsonNode first = list.get(0);
                    if (first.hasNonNull("plainLyrics")) {
                        plain = first.get("plainLyrics").asText();
                        source = "lrclib-search-plain";
                    }
                }
            }
        }

        // 3. lyrics.ovh
        if (synced == null && (plain == null || plain.isBlank()) && !a.isBlank()) {
            JsonNode ovh = fetchJson("https://api.lyrics.ovh/v1/" + enc(a) + "/" + enc(t));
            if (ovh != null && ovh.hasNonNull("lyrics") && !ovh.get("lyrics").asText("").isBlank()) {
                plain = ovh.get("lyrics").asText();
                source = "lyrics.ovh";
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("title", t);
        out.put("artist", a);
        out.put("syncedLyrics", synced);
        out.put("plainLyrics", plain);
        out.put("source", source);
        out.put("synced", synced != null);
        out.put("found", synced != null || (plain != null && !plain.isBlank()));
        return out;
    }

    /** Lists every source that can answer, for health/debug checks. */
    @GetMapping("/sources")
    public List<Map<String, Object>> sources() {
        List<Map<String, Object>> out = new ArrayList<>();
        out.add(Map.of("name", "lrclib", "url", "https://lrclib.net/api/get", "synced", true));
        out.add(Map.of("name", "lyrics.ovh", "url", "https://api.lyrics.ovh/v1", "synced", false));
        return out;
    }

    private JsonNode fetchJson(String url) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(8))
                .header("User-Agent", "SaavanMusic/4.4 (https://saavan-server.onrender.com)")
                .header("Accept", "application/json")
                .GET()
                .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() < 200 || res.statusCode() >= 300) return null;
            return mapper.readTree(res.body());
        } catch (Exception e) {
            log.debug("Lyrics source failed {}: {}", url, e.getMessage());
            return null;
        }
    }

    private static String enc(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8);
    }
}
