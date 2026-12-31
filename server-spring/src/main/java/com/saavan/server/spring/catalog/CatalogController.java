package com.saavan.server.spring.catalog;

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
import java.util.ArrayList;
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

    public CatalogController(CatalogProviderClient providers, JdbcTemplate jdbc, AdminService admin) {
        this.providers = providers;
        this.jdbc = jdbc;
        this.admin = admin;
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
            items.addAll(providers.searchItunesPodcasts("top podcasts", Math.min(capped, 10)));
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
