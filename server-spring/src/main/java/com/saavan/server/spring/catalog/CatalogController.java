package com.saavan.server.spring.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saavan.server.spring.admin.AdminService;
import com.saavan.server.spring.security.UnauthorizedException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Catalog APIs for the mobile app: songs from JioSaavn, YouTube and Spotify, plus podcasts.
 * Public read endpoints (like the public website); writes to user state need a user token.
 */
@RestController
public class CatalogController {

    private final CatalogProviderClient providers;
    private final JdbcTemplate jdbc;
    private final AdminService admin;
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).followRedirects(HttpClient.Redirect.NORMAL).build();

    public CatalogController(CatalogProviderClient providers, JdbcTemplate jdbc, AdminService admin, ObjectMapper mapper) {
        this.providers = providers;
        this.jdbc = jdbc;
        this.admin = admin;
        this.mapper = mapper;
    }

    // ---------- public catalog ----------

    @GetMapping("/api/catalog/providers")
    public Map<String, Object> providers() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("providers", providers.providerStatus());
        return out;
    }

    @GetMapping("/api/catalog/search")
    public Map<String, Object> search(@RequestParam(name = "q", required = false, defaultValue = "") String q,
                                      @RequestParam(name = "type", required = false, defaultValue = "song") String type,
                                      @RequestParam(name = "source", required = false, defaultValue = "all") String source,
                                      @RequestParam(name = "limit", required = false, defaultValue = "20") int limit) {
        String query = q == null ? "" : q.trim();
        if (query.isEmpty()) throw new IllegalArgumentException("q is required");
        if (query.length() > 120) query = query.substring(0, 120);
        int capped = Math.max(1, Math.min(limit, 30));
        String src = source == null ? "all" : source.toLowerCase(Locale.ROOT);
        String kind = type == null ? "song" : type.toLowerCase(Locale.ROOT);

        List<Map<String, Object>> items = new ArrayList<>();
        List<String> tried = new ArrayList<>();
        if ("podcast".equals(kind)) {
            if ("all".equals(src) || "itunes".equals(src)) {
                tried.add("itunes-podcasts");
                items.addAll(providers.searchItunesPodcasts(query, capped));
            }
            if ("all".equals(src) || "jiosaavn".equals(src)) {
                tried.add("jiosaavn-podcasts");
                items.addAll(providers.searchJiosaavnPodcasts(query, Math.min(capped, 10)));
            }
            if ("all".equals(src) || "youtube".equals(src)) {
                tried.add("youtube-podcasts");
                items.addAll(providers.searchYouTubePodcasts(query, Math.min(capped, 10)));
            }
        } else {
            // Dual-API chain: JioSaavn metadata first, iTunes official playable previews as companion/fallback,
            // Deezer as a second independent fallback, YouTube when configured.
            if ("all".equals(src) || "jiosaavn".equals(src)) {
                tried.add("jiosaavn");
                for (Map<String, Object> item : providers.searchJiosaavn(query, capped)) {
                    item.putIfAbsent("links", CatalogProviderClient.musicLinks(
                        String.valueOf(item.getOrDefault("title", "")),
                        String.valueOf(item.getOrDefault("artist", ""))));
                    items.add(item);
                }
            }
            if ("all".equals(src) || "itunes".equals(src)) {
                tried.add("itunes");
                int previewLimit = items.isEmpty() ? capped : Math.min(capped, 8);
                items.addAll(providers.searchItunesSongs(query, previewLimit));
            }
            if (items.isEmpty() && ("all".equals(src) || "deezer".equals(src))) {
                tried.add("deezer");
                items.addAll(providers.searchDeezerSongs(query, capped));
            }
            if ("all".equals(src) || "youtube".equals(src)) {
                tried.add("youtube");
                items.addAll(providers.searchYouTube(query, Math.min(capped, 10)));
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("query", query);
        out.put("type", kind);
        out.put("source", src);
        out.put("count", items.size());
        out.put("items", items);
        out.put("apisTried", tried);
        out.put("providers", providers.providerStatus());
        return out;
    }

    /** Primary/secondary iTunes preview search endpoint. */
    @GetMapping("/api/catalog/itunes/search")
    public Map<String, Object> itunesSearch(@RequestParam(name = "q") String q,
                                            @RequestParam(name = "limit", required = false, defaultValue = "20") int limit) {
        List<Map<String, Object>> items = providers.searchItunesSongs(q, limit);
        return Map.of("query", q, "provider", "itunes", "count", items.size(), "items", items);
    }

    /** Secondary Deezer preview search endpoint. */
    @GetMapping("/api/catalog/deezer/search")
    public Map<String, Object> deezerSearch(@RequestParam(name = "q") String q,
                                            @RequestParam(name = "limit", required = false, defaultValue = "20") int limit) {
        List<Map<String, Object>> items = providers.searchDeezerSongs(q, limit);
        return Map.of("query", q, "provider", "deezer", "count", items.size(), "items", items);
    }

    /** Redirects to the official 30-second Apple/iTunes preview audio. */
    @GetMapping("/api/catalog/itunes/preview/{id}")
    public ResponseEntity<?> itunesPreview(@PathVariable("id") String id) {
        String url = providers.itunesPreviewUrl(id);
        if (url != null) return redirect(url);
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "preview unavailable"));
    }

    /** Official platform deep links for a song (JioSaavn, YouTube, Spotify, Amazon Music, Apple Music). */
    @GetMapping("/api/catalog/links")
    public Map<String, Object> musicLinks(@RequestParam(name = "q", required = false, defaultValue = "") String q,
                                          @RequestParam(name = "title", required = false, defaultValue = "") String title,
                                          @RequestParam(name = "artist", required = false, defaultValue = "") String artist) {
        String t = title.isBlank() ? q : title;
        return Map.of("query", q, "title", t, "links", CatalogProviderClient.musicLinks(t, artist));
    }

    /** Redirects to a playable audio URL. YouTube items use the embedded player and have no direct URL. */
    @GetMapping("/api/catalog/songs/{source}/{id}/stream")
    public ResponseEntity<?> songStream(@PathVariable("source") String source, @PathVariable("id") String id) {
        String src = source.toLowerCase(Locale.ROOT);
        if ("jiosaavn".equals(src)) {
            String url = providers.resolveJiosaavnStream(id);
            if (url != null) return redirect(url);
            Map<String, Object> song = providers.jiosaavnSong(id);
            // Dual-API fallback: without a licensed JioSaavn gateway, resolve the same
            // track's official iTunes/Apple 30s preview so ExoPlayer gets a playable 302
            // instead of a 422 JSON error that triggers long retry loops on the device.
            String preview = itunesPreviewForSong(song);
            if (preview != null) return redirect(preview);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("error", "Direct JioSaavn streaming needs a licensed API base (SAAVAN_SAAVN_API_BASE). Use webUrl to play on JioSaavn.");
            body.put("webUrl", song == null ? null : song.get("webUrl"));
            return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(body);
        }
        if ("itunes".equals(src)) {
            String url = providers.itunesPreviewUrl(id);
            if (url != null) return redirect(url);
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "iTunes preview unavailable"));
        }
        if ("youtube".equals(src)) {
            return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(Map.of("error", "YouTube tracks play in the embedded player", "webUrl", "https://www.youtube.com/watch?v=" + id));
        }
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", "unknown source"));
    }

    @GetMapping("/api/catalog/podcasts")
    public Map<String, Object> podcasts(@RequestParam(name = "q", required = false, defaultValue = "") String q,
                                        @RequestParam(name = "limit", required = false, defaultValue = "20") int limit) {
        int capped = Math.max(1, Math.min(limit, 50));
        String query = q == null ? "" : q.trim();
        List<Map<String, Object>> items = new ArrayList<>();
        List<Map<String, Object>> rows = query.isEmpty()
            ? jdbc.queryForList("SELECT * FROM podcasts WHERE active ORDER BY featured DESC, id LIMIT ?", capped)
            : jdbc.queryForList("SELECT * FROM podcasts WHERE active AND (LOWER(title) LIKE ? OR LOWER(publisher) LIKE ?) ORDER BY featured DESC, id LIMIT ?",
                "%" + query.toLowerCase(Locale.ROOT) + "%", "%" + query.toLowerCase(Locale.ROOT) + "%", capped);
        for (Map<String, Object> r : rows) items.add(podcastJson(r));
        if (query.isEmpty()) {
            items.addAll(providers.searchItunesPodcasts("top podcasts", capped));
            if (items.size() < capped) items.addAll(providers.searchItunesPodcasts("podcast", capped));
            items = dedupeItems(items, capped);
        } else {
            List<Map<String, Object>> itunes = providers.searchItunesPodcasts(query, Math.min(capped, 20));
            items.addAll(itunes);
            if (items.size() < capped) items.addAll(providers.searchYouTubePodcasts(query, Math.min(capped, 10)));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("query", query);
        out.put("count", items.size());
        out.put("items", items);
        out.put("source", "saavan+itunes");
        return out;
    }

    @GetMapping("/api/catalog/podcasts/{id}/episodes")
    public Map<String, Object> podcastEpisodes(@PathVariable("id") String id,
                                               @RequestParam(name = "source", required = false, defaultValue = "auto") String source,
                                               @RequestParam(name = "limit", required = false, defaultValue = "30") int limit) {
        int capped = Math.max(1, Math.min(limit, 50));
        List<Map<String, Object>> items = new ArrayList<>();
        boolean numeric = id.matches("\\d{1,18}");
        if ("itunes".equalsIgnoreCase(source) || ("auto".equalsIgnoreCase(source) && numeric && id.length() > 9)) {
            items.addAll(providers.itunesEpisodes(id, capped));
        }
        if (items.isEmpty() && numeric && id.length() <= 9) {
            List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, title, description, audio_url, duration_seconds, published_at FROM podcast_episodes WHERE podcast_id = ? ORDER BY published_at DESC NULLS LAST, id DESC LIMIT ?",
                Long.parseLong(id), capped);
            for (Map<String, Object> r : rows) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", String.valueOf(r.get("id")));
                m.put("title", r.get("title"));
                m.put("description", r.get("description"));
                m.put("audioUrl", r.get("audio_url"));
                m.put("durationSeconds", r.get("duration_seconds"));
                m.put("publishedAt", String.valueOf(r.get("published_at")));
                items.add(m);
            }
        }
        if (items.isEmpty() && "auto".equalsIgnoreCase(source) && numeric) {
            items.addAll(providers.itunesEpisodes(id, capped));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("podcastId", id);
        out.put("count", items.size());
        out.put("items", items);
        return out;
    }

    @GetMapping("/api/catalog/featured")
    public Map<String, Object> featured(@RequestParam(name = "section", required = false, defaultValue = "") String section) {
        List<Map<String, Object>> rows = section == null || section.isBlank()
            ? jdbc.queryForList("SELECT * FROM featured_songs WHERE active ORDER BY section, sort_order, id")
            : jdbc.queryForList("SELECT * FROM featured_songs WHERE active AND section = ? ORDER BY sort_order, id", section);
        List<Map<String, Object>> items = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("source", r.get("provider"));
            m.put("id", r.get("source_id"));
            m.put("title", r.get("title"));
            m.put("artist", r.get("artist"));
            m.put("artworkUrl", r.get("artwork_url"));
            m.put("section", r.get("section"));
            m.put("streamUrl", r.get("stream_url"));
            items.add(m);
        }
        // Dual-API fallback so Home & Discovery is never empty on a fresh install.
        if (items.isEmpty()) {
            items.addAll(providers.itunesTopSongs(20));
            if (items.isEmpty()) {
                Object trending = providers.jiosaavnTrending(15).get("items");
                if (trending instanceof List<?> list) {
                    for (Object o : list) {
                        if (!(o instanceof Map<?, ?> raw)) continue;
                        @SuppressWarnings("unchecked")
                        Map<String, Object> t = (Map<String, Object>) raw;
                        t.putIfAbsent("links", CatalogProviderClient.musicLinks(
                            String.valueOf(t.getOrDefault("title", "")),
                            String.valueOf(t.getOrDefault("artist", ""))));
                        items.add(t);
                    }
                }
            }
        }
        return Map.of("count", items.size(), "items", items);
    }

    @GetMapping("/api/catalog/genres")
    public Map<String, Object> genres() {
        List<Map<String, Object>> genres = new ArrayList<>();
        String[][] all = {
            {"Electronic", "EDM · Synth"}, {"Jazz", "Nu-Jazz · Swing"}, {"Bollywood", "Hindi Hits"},
            {"Hip-Hop & Rap", "Trap · Boom Bap"}, {"Pop", "Global Charts"}, {"Punjabi", "Bhangra · Urban"},
            {"R&B & Soul", "Neo-Soul"}, {"Rock", "Alt · Classic"}, {"Indie", "Alternative"},
            {"Lo-Fi Beats", "Study · Chill"}, {"House & Techno", "Club · Deep"}, {"Ambient", "Atmospheric"},
            {"K-Pop", "Seoul · Dance"}, {"Indie India", "Desi Acoustic"}, {"Sufi & Ghazal", "Soulful"},
            {"Hindustani", "Raga · Sitar"}, {"Tamil & Telugu", "South Hits"}, {"Synthwave", "Retro · 80s"},
            {"Classical", "Orchestral · Piano"}, {"Acoustic & Folk", "Unplugged"}, {"Deep Focus", "Work · Flow"},
            {"Workout", "High Energy"}, {"Late Night Drive", "Midnight Vibes"}, {"Party & Club", "Weekend Mix"}
        };
        for (String[] g : all) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", g[0]);
            m.put("subtitle", g[1]);
            genres.add(m);
        }
        return Map.of("count", genres.size(), "genres", genres);
    }

    /** Records a play from the app. Works with or without a user token. */
    @PostMapping("/api/catalog/plays")
    public Map<String, Object> recordPlay(@RequestBody(required = false) Map<String, Object> body,
                                          @AuthenticationPrincipal Jwt jwt) {
        if (body == null) throw new IllegalArgumentException("body is required");
        String provider = str(body.get("source"), "saavan");
        String sourceId = str(body.get("id"), "");
        if (sourceId.isBlank()) throw new IllegalArgumentException("id is required");
        String title = str(body.get("title"), "");
        String artist = str(body.get("artist"), "");
        int seconds = 0;
        Object raw = body.get("secondsPlayed");
        if (raw instanceof Number n) seconds = Math.max(0, n.intValue());
        String phone = jwt == null ? null : jwt.getSubject();
        jdbc.update("INSERT INTO catalog_plays (phone, provider, source_id, title, artist, seconds_played) VALUES (?,?,?,?,?,?)",
            phone, provider, sourceId, title, artist, seconds);
        return Map.of("recorded", true);
    }

    // ---------- JioSaavn catalog API (songs, albums, artists, playlists, trending) ----------

    @GetMapping("/api/catalog/jiosaavn/search")
    public Map<String, Object> jiosaavnSearch(@RequestParam(name = "q") String q,
                                              @RequestParam(name = "type", required = false, defaultValue = "song") String type,
                                              @RequestParam(name = "page", required = false, defaultValue = "1") int page,
                                              @RequestParam(name = "limit", required = false, defaultValue = "20") int limit) {
        String query = cleanQuery(q);
        return providers.searchJiosaavnPaged(query, type, Math.max(1, page), clamp(limit, 1, 50));
    }

    @GetMapping("/api/catalog/jiosaavn/songs/{id}")
    public ResponseEntity<Map<String, Object>> jiosaavnSong(@PathVariable("id") String id) {
        Map<String, Object> song = providers.jiosaavnSong(safeId(id));
        if (song == null) return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "song not found"));
        return ResponseEntity.ok(song);
    }

    @GetMapping("/api/catalog/jiosaavn/albums/{id}")
    public ResponseEntity<Map<String, Object>> jiosaavnAlbum(@PathVariable("id") String id) {
        Map<String, Object> album = providers.jiosaavnAlbum(safeId(id));
        if (album == null) return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "album not found"));
        return ResponseEntity.ok(album);
    }

    @GetMapping("/api/catalog/jiosaavn/artists/{id}")
    public ResponseEntity<Map<String, Object>> jiosaavnArtist(@PathVariable("id") String id,
                                                              @RequestParam(name = "limit", required = false, defaultValue = "20") int limit) {
        Map<String, Object> artist = providers.jiosaavnArtist(safeId(id), clamp(limit, 1, 50));
        if (artist == null) return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "artist not found"));
        return ResponseEntity.ok(artist);
    }

    @GetMapping("/api/catalog/jiosaavn/trending")
    public Map<String, Object> jiosaavnTrending(@RequestParam(name = "limit", required = false, defaultValue = "20") int limit) {
        return providers.jiosaavnTrending(clamp(limit, 1, 50));
    }

    // ---------- YouTube catalog API (official Data API v3, playback in embedded player) ----------

    @GetMapping("/api/catalog/youtube/search")
    public Map<String, Object> youtubeSearch(@RequestParam(name = "q") String q,
                                             @RequestParam(name = "type", required = false, defaultValue = "video") String type,
                                             @RequestParam(name = "page", required = false, defaultValue = "1") int page,
                                             @RequestParam(name = "limit", required = false, defaultValue = "20") int limit,
                                             @RequestParam(name = "order", required = false, defaultValue = "relevance") String order,
                                             @RequestParam(name = "musicOnly", required = false, defaultValue = "false") boolean musicOnly) {
        String query = cleanQuery(q);
        return providers.searchYouTubePaged(query, type, Math.max(1, page), clamp(limit, 1, 50), order, musicOnly);
    }

    @GetMapping("/api/catalog/youtube/videos/{id}")
    public ResponseEntity<Map<String, Object>> youtubeVideo(@PathVariable("id") String id) {
        Map<String, Object> video = providers.youtubeVideo(safeId(id));
        if (video == null) return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "video not found or YouTube key not configured"));
        return ResponseEntity.ok(video);
    }

    @GetMapping("/api/catalog/youtube/playlists/{id}")
    public ResponseEntity<Map<String, Object>> youtubePlaylist(@PathVariable("id") String id) {
        Map<String, Object> playlist = providers.youtubePlaylist(safeId(id));
        if (playlist == null) return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "playlist not found or YouTube key not configured"));
        return ResponseEntity.ok(playlist);
    }

    @GetMapping("/api/catalog/youtube/trending")
    public Map<String, Object> youtubeTrending(@RequestParam(name = "limit", required = false, defaultValue = "20") int limit,
                                               @RequestParam(name = "region", required = false, defaultValue = "IN") String region) {
        return providers.youtubeTrendingMusic(clamp(limit, 1, 50), region);
    }

    // ---------- companion APIs: suggestions, trending previews, playlist import ----------

    /** 4-6 playable suggestions from the same mood/artist as the seed (song that just ended). */
    @GetMapping("/api/catalog/suggestions")
    public Map<String, Object> suggestions(@RequestParam(name = "seed", required = false, defaultValue = "") String seed,
                                           @RequestParam(name = "limit", required = false, defaultValue = "6") int limit) {
        int capped = clamp(limit, 1, 12);
        String query = seed == null ? "" : seed.trim();
        if (query.isEmpty()) query = "top hits";
        List<Map<String, Object>> items = new ArrayList<>(providers.searchItunesSongs(query, capped));
        if (items.size() < capped) {
            for (Map<String, Object> item : providers.searchJiosaavn(query, capped)) {
                if (items.size() >= capped) break;
                item.putIfAbsent("links", CatalogProviderClient.musicLinks(
                    String.valueOf(item.getOrDefault("title", "")), String.valueOf(item.getOrDefault("artist", ""))));
                items.add(item);
            }
        }
        items = dedupeItems(items, capped);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("seed", query);
        out.put("count", items.size());
        out.put("items", items);
        return out;
    }

    /** Trending songs with official 30-second preview audio for the public website player. */
    @GetMapping("/api/catalog/trending/previews")
    public Map<String, Object> trendingPreviews(@RequestParam(name = "limit", required = false, defaultValue = "12") int limit) {
        int capped = clamp(limit, 1, 30);
        List<Map<String, Object>> items = new ArrayList<>(providers.itunesTopSongs(capped));
        if (items.isEmpty()) items.addAll(providers.searchItunesSongs("top hits", capped));
        if (items.isEmpty()) items.addAll(providers.searchDeezerSongs("top hits", capped));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("count", items.size());
        out.put("source", "saavan+itunes");
        out.put("items", items);
        return out;
    }

    /**
     * Imports a playlist link (Spotify, YouTube, Apple Music, JioSaavn) into the Saavan catalog.
     * The result always uses Saavan's own catalog items so playback stays inside Saavan.
     */
    @GetMapping("/api/catalog/import/playlist")
    public Map<String, Object> importPlaylist(@RequestParam(name = "url") String url) {
        if (url == null || url.isBlank()) throw new IllegalArgumentException("url is required");
        String link = url.trim();
        if (!link.startsWith("http://") && !link.startsWith("https://")) throw new IllegalArgumentException("url must start with http");
        String lower = link.toLowerCase(Locale.ROOT);
        String platform;
        String title = "";
        String query = "";
        List<Map<String, Object>> items = new ArrayList<>();

        if (lower.contains("youtube.com") || lower.contains("youtu.be")) {
            platform = "youtube";
            String listId = paramValue(link, "list");
            if (!listId.isBlank()) {
                Map<String, Object> pl = providers.youtubePlaylist(listId);
                if (pl != null) {
                    title = String.valueOf(pl.getOrDefault("title", ""));
                    Object vids = pl.get("videos");
                    if (vids instanceof List<?> list) {
                        for (Object o : list) if (o instanceof Map<?, ?> raw) {
                            @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) raw;
                            items.add(m);
                        }
                    }
                }
            }
            if (query.isBlank() && !title.isBlank()) query = title;
        } else if (lower.contains("spotify.com") || lower.contains("spotify:")) {
            platform = "spotify";
            title = fetchOEmbedTitle("https://open.spotify.com/oembed?url=" + enc(link));
            query = title;
        } else if (lower.contains("music.apple.com") || lower.contains("itunes.apple.com")) {
            platform = "apple_music";
            query = slugFromUrl(link);
            title = query;
        } else if (lower.contains("jiosaavn.com") || lower.contains("saavn.com")) {
            platform = "jiosaavn";
            query = slugFromUrl(link);
            title = query;
        } else {
            platform = "link";
            query = slugFromUrl(link);
            title = query;
        }
        if (query.isBlank()) query = "top hits";

        if (items.isEmpty()) {
            List<Map<String, Object>> saavanCatalog = new ArrayList<>();
            for (Map<String, Object> item : providers.searchJiosaavn(query, 15)) {
                item.putIfAbsent("links", CatalogProviderClient.musicLinks(
                    String.valueOf(item.getOrDefault("title", "")), String.valueOf(item.getOrDefault("artist", ""))));
                saavanCatalog.add(item);
            }
            saavanCatalog.addAll(providers.searchItunesSongs(query, 15));
            items = dedupeItems(saavanCatalog, 30);
        }
        if (title.isBlank()) title = query;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("platform", platform);
        out.put("title", title);
        out.put("query", query);
        out.put("source", "saavan");
        out.put("count", items.size());
        out.put("items", items);
        return out;
    }

    private static String paramValue(String url, String key) {
        try {
            for (String pair : URIsplit(url)) {
                int eq = pair.indexOf('=');
                if (eq > 0 && pair.substring(0, eq).equals(key)) return pair.substring(eq + 1);
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private static List<String> URIsplit(String url) {
        List<String> out = new ArrayList<>();
        int q = url.indexOf('?');
        if (q < 0) return out;
        String query = url.substring(q + 1);
        int hash = query.indexOf('#');
        if (hash >= 0) query = query.substring(0, hash);
        for (String part : query.split("&")) if (!part.isBlank()) out.add(part);
        return out;
    }

    private static String slugFromUrl(String url) {
        try {
            String path = URI.create(url).getPath();
            if (path == null || path.isBlank()) return "";
            String[] parts = path.split("/");
            String best = "";
            for (String p : parts) {
                if (p.length() > best.length() && !p.matches("[a-z]{2}(-[a-z]{2})?")) best = p;
            }
            best = java.net.URLDecoder.decode(best, StandardCharsets.UTF_8);
            best = best.replaceAll("[._-]+", " ").replaceAll("[^A-Za-z0-9 ]", " ").trim();
            return best.length() > 80 ? best.substring(0, 80) : best;
        } catch (Exception e) {
            return "";
        }
    }

    private String fetchOEmbedTitle(String url) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(8))
                .header("User-Agent", "SaavanMusic/4.4")
                .header("Accept", "application/json")
                .GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() < 200 || res.statusCode() >= 300) return "";
            JsonNode node = mapper.readTree(res.body());
            String t = node.path("title").asText("");
            return t.length() > 80 ? t.substring(0, 80) : t;
        } catch (Exception e) {
            return "";
        }
    }

    private static String enc(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8);
    }

    private static List<Map<String, Object>> dedupeItems(List<Map<String, Object>> items, int limit) {
        List<Map<String, Object>> out = new ArrayList<>();
        java.util.Set<String> seen = new HashSet<>();
        for (Map<String, Object> item : items) {
            String key = String.valueOf(item.getOrDefault("source", "")) + ":" + String.valueOf(item.getOrDefault("id", ""));
            if (seen.add(key)) out.add(item);
            if (out.size() >= limit) break;
        }
        return out;
    }

    // ---------- admin catalog management (X-Admin-Key) ----------

    @GetMapping("/api/admin/catalog/overview")
    public Map<String, Object> adminOverview(@RequestHeader(value = "X-Admin-Key", required = false) String key) {
        requireAdmin(key);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("podcasts", count("SELECT COUNT(*) FROM podcasts"));
        out.put("podcastEpisodes", count("SELECT COUNT(*) FROM podcast_episodes"));
        out.put("featuredSongs", count("SELECT COUNT(*) FROM featured_songs"));
        out.put("catalogPlays", count("SELECT COUNT(*) FROM catalog_plays"));
        out.put("supportMessages", count("SELECT COUNT(*) FROM support_messages WHERE status = 'open'"));
        out.put("providers", providers.providerStatus());
        return out;
    }

    @GetMapping("/api/admin/catalog/podcasts")
    public List<Map<String, Object>> adminPodcasts(@RequestHeader(value = "X-Admin-Key", required = false) String key) {
        requireAdmin(key);
        return jdbc.queryForList("SELECT * FROM podcasts ORDER BY id DESC").stream().map(this::podcastJson).toList();
    }

    @PostMapping("/api/admin/catalog/podcasts")
    public Map<String, Object> adminSavePodcast(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                                @RequestBody Map<String, Object> body) {
        requireAdmin(key);
        String title = str(body.get("title"), "").trim();
        if (title.isEmpty()) throw new IllegalArgumentException("title is required");
        String publisher = str(body.get("publisher"), "");
        String description = str(body.get("description"), "");
        String imageUrl = str(body.get("imageUrl"), "");
        String feedUrl = str(body.get("feedUrl"), "");
        String category = str(body.get("category"), "");
        boolean featured = Boolean.parseBoolean(String.valueOf(body.getOrDefault("featured", false)));
        Object rawId = body.get("id");
        if (rawId instanceof Number num) {
            jdbc.update("UPDATE podcasts SET title=?, publisher=?, description=?, image_url=?, feed_url=?, category=?, featured=? WHERE id=?",
                title, publisher, description, imageUrl, feedUrl, category, featured, num.longValue());
            return Map.of("updated", true, "id", num.longValue());
        }
        Long id = jdbc.queryForObject(
            "INSERT INTO podcasts (title, publisher, description, image_url, feed_url, category, featured) VALUES (?,?,?,?,?,?,?) RETURNING id",
            Long.class, title, publisher, description, imageUrl, feedUrl, category, featured);
        return Map.of("created", true, "id", id == null ? 0 : id);
    }

    @DeleteMapping("/api/admin/catalog/podcasts/{id}")
    public Map<String, Object> adminDeletePodcast(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                                  @PathVariable("id") long id) {
        requireAdmin(key);
        int n = jdbc.update("DELETE FROM podcasts WHERE id = ?", id);
        return Map.of("deleted", n);
    }

    @PostMapping("/api/admin/catalog/podcasts/{id}/episodes")
    public Map<String, Object> adminAddEpisode(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                               @PathVariable("id") long id, @RequestBody Map<String, Object> body) {
        requireAdmin(key);
        String title = str(body.get("title"), "").trim();
        if (title.isEmpty()) throw new IllegalArgumentException("title is required");
        String description = str(body.get("description"), "");
        String audioUrl = str(body.get("audioUrl"), "");
        int duration = body.get("durationSeconds") instanceof Number n ? n.intValue() : 0;
        Long episodeId = jdbc.queryForObject(
            "INSERT INTO podcast_episodes (podcast_id, title, description, audio_url, duration_seconds) VALUES (?,?,?,?,?) RETURNING id",
            Long.class, id, title, description, audioUrl, duration);
        return Map.of("created", true, "id", episodeId == null ? 0 : episodeId);
    }

    @GetMapping("/api/admin/catalog/featured")
    public List<Map<String, Object>> adminFeatured(@RequestHeader(value = "X-Admin-Key", required = false) String key) {
        requireAdmin(key);
        return jdbc.queryForList("SELECT * FROM featured_songs ORDER BY section, sort_order, id");
    }

    @PostMapping("/api/admin/catalog/featured")
    public Map<String, Object> adminAddFeatured(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                                @RequestBody Map<String, Object> body) {
        requireAdmin(key);
        String provider = str(body.get("provider"), "").trim();
        String sourceId = str(body.get("sourceId"), "").trim();
        String title = str(body.get("title"), "").trim();
        if (provider.isEmpty() || sourceId.isEmpty() || title.isEmpty()) {
            throw new IllegalArgumentException("provider, sourceId and title are required");
        }
        String artist = str(body.get("artist"), "");
        String artwork = str(body.get("artworkUrl"), "");
        String stream = str(body.get("streamUrl"), "");
        String section = str(body.get("section"), "new_releases");
        int sort = body.get("sortOrder") instanceof Number n ? n.intValue() : 0;
        jdbc.update("INSERT INTO featured_songs (provider, source_id, title, artist, artwork_url, stream_url, section, sort_order) VALUES (?,?,?,?,?,?,?,?) " +
                "ON CONFLICT (provider, source_id, section) DO UPDATE SET title=EXCLUDED.title, artist=EXCLUDED.artist, artwork_url=EXCLUDED.artwork_url, stream_url=EXCLUDED.stream_url, sort_order=EXCLUDED.sort_order, active=TRUE",
            provider, sourceId, title, artist, artwork, stream, section, sort);
        return Map.of("saved", true);
    }

    @DeleteMapping("/api/admin/catalog/featured/{id}")
    public Map<String, Object> adminDeleteFeatured(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                                   @PathVariable("id") long id) {
        requireAdmin(key);
        return Map.of("deleted", jdbc.update("DELETE FROM featured_songs WHERE id = ?", id));
    }

    @GetMapping("/api/admin/catalog/support")
    public List<Map<String, Object>> adminSupport(@RequestHeader(value = "X-Admin-Key", required = false) String key) {
        requireAdmin(key);
        return jdbc.queryForList("SELECT id, phone, topic, message, status, created_at FROM support_messages ORDER BY id DESC LIMIT 200");
    }

    @PostMapping("/api/admin/catalog/support/{id}/close")
    public Map<String, Object> adminCloseSupport(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                                 @PathVariable("id") long id) {
        requireAdmin(key);
        return Map.of("updated", jdbc.update("UPDATE support_messages SET status = 'closed' WHERE id = ?", id));
    }

    // ---------- helpers ----------

    private ResponseEntity<?> redirect(String url) {
        return ResponseEntity.status(HttpStatus.FOUND).header(HttpHeaders.LOCATION, URI.create(url).toString()).build();
    }

    /**
     * Finds an official iTunes/Apple preview for a JioSaavn track by matching
     * "title artist". Returns the direct preview URL, or null when none matches.
     * Best-effort only: any provider failure returns null so the caller can fall
     * back to its normal error response.
     */
    private String itunesPreviewForSong(Map<String, Object> song) {
        if (song == null) return null;
        try {
            String title = String.valueOf(song.getOrDefault("title", "")).trim();
            String artist = String.valueOf(song.getOrDefault("artist", "")).trim();
            if (title.isEmpty() || "null".equals(title)) return null;
            String query = artist.isEmpty() || "null".equals(artist) ? title : title + " " + artist;
            List<Map<String, Object>> matches = providers.searchItunesSongs(query, 5);
            if (matches == null) return null;
            for (Map<String, Object> m : matches) {
                Object p = m.get("previewUrl");
                if (p != null && !String.valueOf(p).isBlank()) return String.valueOf(p);
            }
        } catch (Exception e) {
            // Fallback resolution is optional; ignore and let the 422 path respond.
        }
        return null;
    }

    private Map<String, Object> podcastJson(Map<String, Object> r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("source", r.get("source"));
        m.put("id", String.valueOf(r.get("id")));
        m.put("dbId", r.get("id"));
        m.put("title", r.get("title"));
        m.put("publisher", r.get("publisher"));
        m.put("description", r.get("description"));
        m.put("artworkUrl", r.get("image_url"));
        m.put("feedUrl", r.get("feed_url"));
        m.put("category", r.get("category"));
        m.put("featured", r.get("featured"));
        m.put("streamType", "rss");
        return m;
    }

    private long count(String sql) {
        Long n = jdbc.queryForObject(sql, Long.class);
        return n == null ? 0 : n;
    }

    private void requireAdmin(String key) {
        if (!admin.isConfigured()) throw new UnauthorizedException("admin key not configured");
        if (!admin.isAuthorized(key)) throw new UnauthorizedException("invalid admin key");
    }

    private static String str(Object o, String fallback) {
        if (o == null) return fallback;
        String s = String.valueOf(o).trim();
        return s.isEmpty() ? fallback : s;
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(v, max));
    }

    private static String cleanQuery(String q) {
        String query = q == null ? "" : q.trim();
        if (query.isEmpty()) throw new IllegalArgumentException("q is required");
        return query.length() > 120 ? query.substring(0, 120) : query;
    }

    private static String safeId(String id) {
        String v = id == null ? "" : id.trim();
        if (v.isEmpty() || v.length() > 80 || !v.matches("[A-Za-z0-9_,.-]+")) throw new IllegalArgumentException("invalid id");
        return v;
    }
}
