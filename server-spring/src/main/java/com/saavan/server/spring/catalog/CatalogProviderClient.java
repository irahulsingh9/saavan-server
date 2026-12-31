package com.saavan.server.spring.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Music catalog providers.
 *
 *  - JioSaavn: catalog metadata from the public JioSaavn web API (search songs / albums / artists /
 *    playlists, song details, album details, artist page, trending). JioSaavn serves encrypted media
 *    URLs; direct audio streaming is used only when a licensed/self-hosted gateway is set in
 *    SAAVAN_SAAVN_API_BASE. Without it, items carry a webUrl and streamType "external".
 *  - Spotify: official Web API (client credentials) for full catalog metadata - search tracks,
 *    albums, artists, playlists, album tracks, artist top tracks, new releases. Playback is the
 *    official 30 second preview_url only; full tracks stay in the Spotify app (webUrl).
 *  - YouTube: official Data API v3 metadata only (embedded player for playback).
 *  - Podcasts: iTunes Search API (search, artwork, RSS episode audio URLs).
 */
@Service
public class CatalogProviderClient {

    private static final Logger log = LoggerFactory.getLogger(CatalogProviderClient.class);
    private static final String JIO = "https://www.jiosaavn.com/api.php?__call=";
    private static final String JIO_PARAMS = "&_format=json&_marker=0&api_version=4&ctx=web6dot0";

    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build();

    private final String saavnBase;
    private final String youtubeKey;
    private final String spotifyClientId;
    private final String spotifySecret;

    private volatile String spotifyToken;
    private volatile long spotifyTokenExpiry;

    public CatalogProviderClient(ObjectMapper mapper,
                                 @Value("${saavan.catalog.saavn-base:}") String saavnBase,
                                 @Value("${saavan.catalog.youtube-key:}") String youtubeKey,
                                 @Value("${saavan.catalog.spotify-client-id:}") String spotifyClientId,
                                 @Value("${saavan.catalog.spotify-client-secret:}") String spotifySecret) {
        this.mapper = mapper;
        this.saavnBase = saavnBase == null ? "" : saavnBase.trim();
        this.youtubeKey = youtubeKey;
        this.spotifyClientId = spotifyClientId;
        this.spotifySecret = spotifySecret;
    }

    public Map<String, Object> providerStatus() {
        Map<String, Object> jio = new LinkedHashMap<>();
        jio.put("configured", true);
        jio.put("mode", "jiosaavn-web-api");
        jio.put("catalog", "metadata-all");
        jio.put("streaming", saavnBase.isBlank() ? "external-link" : "direct");
        jio.put("licensedStreamGateway", !saavnBase.isBlank());
        Map<String, Object> spot = new LinkedHashMap<>();
        spot.put("configured", !spotifyClientId.isBlank() && !spotifySecret.isBlank());
        spot.put("mode", "web-api");
        spot.put("catalog", "metadata-all");
        spot.put("streaming", "youtube-embed-match");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("jiosaavn", jio);
        out.put("spotify", spot);
        out.put("youtube", Map.of("configured", !youtubeKey.isBlank(), "mode", "data-api-v3", "streaming", "embed-player"));
        out.put("podcasts", Map.of("configured", true, "mode", "itunes-search-api", "streaming", "rss-audio"));
        out.put("itunes", Map.of("configured", true, "mode", "search-api", "streaming", "official-30s-preview"));
        out.put("deezer", Map.of("configured", true, "mode", "public-api", "streaming", "official-30s-preview"));
        return out;
    }

    // =====================================================================
    // iTunes Search API (official 30-second audio previews, no key required)
    // =====================================================================

    /** Searches Apple's official iTunes catalog. Returns items with playable 30-second preview audio. */
    public List<Map<String, Object>> searchItunesSongs(String query, int limit) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (query == null || query.isBlank()) return out;
        String term = query.trim().replace('+', ' ');
        String url = "https://itunes.apple.com/search?term=" + enc(term)
            + "&entity=song&limit=" + Math.max(1, Math.min(limit, 30));
        try {
            JsonNode root = getJson(url);
            JsonNode results = root.path("results");
            if (!results.isArray()) return out;
            for (JsonNode n : results) {
                if (!"song".equals(text(n, "kind"))) continue;
                String id = n.path("trackId").asText("");
                String title = text(n, "trackName");
                if (id.isBlank() || title.isBlank()) continue;
                Map<String, Object> item = baseItem("itunes", id, title);
                item.put("artist", text(n, "artistName"));
                item.put("album", text(n, "collectionName"));
                String art = text(n, "artworkUrl100");
                item.put("artworkUrl", art.replace("100x100bb", "600x600bb"));
                item.put("durationSeconds", (int) (n.path("trackTimeMillis").asLong(0) / 1000));
                item.put("releaseDate", text(n, "releaseDate"));
                item.put("category", text(n, "primaryGenreName"));
                item.put("streamType", "preview");
                item.put("previewUrl", text(n, "previewUrl"));
                item.put("streamUrl", "/api/catalog/itunes/preview/" + enc(id));
                item.put("webUrl", text(n, "trackViewUrl"));
                item.put("links", musicLinks(title, text(n, "artistName")));
                out.add(item);
            }
        } catch (Exception e) {
            log.warn("iTunes search failed: {}", e.getMessage());
        }
        return out;
    }

    /** Official Apple Music top songs chart with 30-second preview audio. */
    public List<Map<String, Object>> itunesTopSongs(int limit) {
        List<Map<String, Object>> out = new ArrayList<>();
        try {
            JsonNode entries = getJson("https://itunes.apple.com/us/rss/topsongs/limit="
                + Math.max(1, Math.min(limit, 50)) + "/json").path("feed").path("entry");
            if (!entries.isArray()) return out;
            for (JsonNode e : entries) {
                String id = e.path("id").path("attributes").path("im:id").asText("");
                String title = text(e.path("im:name"), "label");
                if (id.isBlank() || title.isBlank()) continue;
                String artist = text(e.path("im:artist"), "label");
                Map<String, Object> item = baseItem("itunes", id, title);
                item.put("artist", artist);
                item.put("album", text(e.path("im:albumName"), "label"));
                JsonNode images = e.path("im:image");
                if (images.isArray() && !images.isEmpty()) {
                    item.put("artworkUrl", text(images.get(images.size() - 1), "label")
                        .replace("/100x100bb.jpg", "/600x600bb.jpg"));
                }
                item.put("durationSeconds", 30);
                item.put("streamType", "preview");
                item.put("previewUrl", text(e.path("preview"), "label"));
                item.put("streamUrl", "/api/catalog/itunes/preview/" + enc(id));
                item.put("webUrl", text(e.path("id").path("attributes"), "href"));
                item.put("links", musicLinks(title, artist));
                item.put("section", "top-charts");
                out.add(item);
            }
        } catch (Exception e) {
            log.warn("iTunes top songs failed: {}", e.getMessage());
        }
        return out;
    }

    /** Resolves the official 30-second preview audio URL for an iTunes track id. */
    public String itunesPreviewUrl(String trackId) {
        if (trackId == null || !trackId.matches("\\d{1,18}")) return null;
        try {
            JsonNode root = getJson("https://itunes.apple.com/lookup?id=" + enc(trackId) + "&entity=song");
            JsonNode results = root.path("results");
            if (results.isArray() && !results.isEmpty()) {
                String url = text(results.get(0), "previewUrl");
                if (!url.isBlank()) return url;
            }
        } catch (Exception e) {
            log.warn("iTunes preview lookup failed: {}", e.getMessage());
        }
        return null;
    }

    // =====================================================================
    // Deezer public API (secondary fallback metadata + official preview)
    // =====================================================================

    public List<Map<String, Object>> searchDeezerSongs(String query, int limit) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (query == null || query.isBlank()) return out;
        try {
            JsonNode root = getJson("https://api.deezer.com/search?q=" + enc(query.trim())
                + "&limit=" + Math.max(1, Math.min(limit, 30)));
            JsonNode data = root.path("data");
            if (!data.isArray()) return out;
            for (JsonNode n : data) {
                String id = n.path("id").asText("");
                String title = text(n, "title");
                if (id.isBlank() || title.isBlank()) continue;
                JsonNode artist = n.path("artist");
                JsonNode album = n.path("album");
                String artistName = text(artist, "name");
                Map<String, Object> item = baseItem("deezer", id, title);
                item.put("artist", artistName);
                item.put("album", text(album, "title"));
                item.put("artworkUrl", text(album, "cover_xl"));
                item.put("durationSeconds", n.path("duration").asInt(0));
                item.put("streamType", "preview");
                item.put("previewUrl", text(n, "preview"));
                item.put("webUrl", text(n, "link"));
                item.put("links", musicLinks(title, artistName));
                out.add(item);
            }
        } catch (Exception e) {
            log.warn("Deezer search failed: {}", e.getMessage());
        }
        return out;
    }

    /** Official one-tap links to licensed platforms for a given song. */
    public static Map<String, String> musicLinks(String title, String artist) {
        String q = ((artist == null ? "" : artist.trim()) + " " + (title == null ? "" : title.trim())).trim();
        String e = enc(q);
        Map<String, String> links = new LinkedHashMap<>();
        links.put("jiosaavn", "https://www.jiosaavn.com/search/song/" + e);
        links.put("youtube", "https://www.youtube.com/results?search_query=" + e + "+official+music+video");
        links.put("spotify", "https://open.spotify.com/search/" + e);
        links.put("amazon", "https://music.amazon.com/search/" + e);
        links.put("apple", "https://music.apple.com/us/search?term=" + e);
        return links;
    }

    // =====================================================================
    // JioSaavn
    // =====================================================================

    private JsonNode jio(String callAndQuery) {
        String url = JIO + callAndQuery + JIO_PARAMS;
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(10))
            .header("Accept", "application/json")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Saavan/4.2")
            .GET().build();
        try {
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() / 100 != 2) {
                log.warn("JioSaavn {} returned HTTP {}", callAndQuery, res.statusCode());
                return mapper.createObjectNode();
            }
            return mapper.readTree(res.body());
        } catch (Exception e) {
            log.warn("JioSaavn {} failed: {}", callAndQuery, e.getMessage());
            return mapper.createObjectNode();
        }
    }

    /** Search JioSaavn songs (paged). */
    public List<Map<String, Object>> searchJiosaavnSongs(String query, int page, int limit) {
        JsonNode root = jio("search.getResults&q=" + enc(query) + "&n=" + limit + "&p=" + Math.max(1, page));
        List<Map<String, Object>> out = new ArrayList<>();
        JsonNode results = root.path("results");
        if (results.isArray()) for (JsonNode n : results) out.add(jioSongItem(n));
        return out;
    }

    /** Backwards-compatible helper used by generic search. */
    public List<Map<String, Object>> searchJiosaavn(String query, int limit) {
        return searchJiosaavnSongs(query, 1, limit);
    }

    public Map<String, Object> searchJiosaavnPaged(String query, String type, int page, int limit) {
        String t = type == null ? "song" : type.toLowerCase();
        int p = Math.max(1, page);
        List<Map<String, Object>> items = new ArrayList<>();
        String call;
        switch (t) {
            case "album" -> call = "search.getAlbumResults&q=" + enc(query) + "&n=" + limit + "&p=" + p;
            case "artist" -> call = "search.getArtistResults&q=" + enc(query) + "&n=" + limit + "&p=" + p;
            case "playlist" -> call = "search.getPlaylistResults&q=" + enc(query) + "&n=" + limit + "&p=" + p;
            default -> {
                call = "search.getResults&q=" + enc(query) + "&n=" + limit + "&p=" + p;
                t = "song";
            }
        }
        JsonNode root = jio(call);
        JsonNode results = root.path("results");
        if (results.isArray()) {
            for (JsonNode n : results) {
                switch (t) {
                    case "album" -> items.add(jioAlbumItem(n));
                    case "artist" -> items.add(jioArtistItem(n));
                    case "playlist" -> items.add(jioPlaylistItem(n));
                    default -> items.add(jioSongItem(n));
                }
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("provider", "jiosaavn");
        out.put("type", t);
        out.put("query", query);
        out.put("page", p);
        out.put("total", root.path("total").asInt(0));
        out.put("count", items.size());
        out.put("items", items);
        return out;
    }

    public Map<String, Object> jiosaavnSong(String id) {
        JsonNode root = jio("song.getDetails&pids=" + enc(id));
        JsonNode songs = root.path("songs");
        if (songs.isArray() && songs.size() > 0) return jioSongItem(songs.get(0));
        return null;
    }

    public Map<String, Object> jiosaavnAlbum(String id) {
        // The album details call without ctx returns the song list in the top-level "list" array.
        JsonNode root = jioRaw("content.getAlbumDetails&albumid=" + enc(id));
        if (root.path("id").asText("").isBlank()) return null;
        Map<String, Object> out = jioAlbumItem(root);
        JsonNode songs = root.path("songs");
        if (!songs.isArray() || songs.isEmpty()) songs = root.path("list");
        if ((!songs.isArray() || songs.isEmpty())) songs = root.path("modules").path("songs");
        List<Map<String, Object>> list = new ArrayList<>();
        if (songs.isArray()) for (JsonNode n : songs) list.add(jioSongItem(n));
        out.put("songs", list);
        return out;
    }

    private JsonNode jioRaw(String callAndQuery) {
        String url = JIO + callAndQuery + "&_format=json&_marker=0&api_version=4";
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(10))
            .header("Accept", "application/json")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Saavan/4.2")
            .GET().build();
        try {
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() / 100 != 2) return mapper.createObjectNode();
            return mapper.readTree(res.body());
        } catch (Exception e) {
            log.warn("JioSaavn {} failed: {}", callAndQuery, e.getMessage());
            return mapper.createObjectNode();
        }
    }

    public Map<String, Object> jiosaavnArtist(String id, int songLimit) {
        JsonNode root = jio("artist.getArtistPageDetails&artistId=" + enc(id) + "&n_song=" + songLimit + "&n_album=" + Math.min(songLimit, 10));
        if (root.path("artistId").asText("").isBlank()) return null;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("provider", "jiosaavn");
        out.put("id", root.path("artistId").asText(""));
        out.put("name", text(root, "name"));
        out.put("artworkUrl", text(root, "image"));
        out.put("followerCount", root.path("follower_count").asInt(0));
        out.put("verified", root.path("isVerified").asBoolean(false));
        out.put("bio", text(root, "bio"));
        List<Map<String, Object>> songs = new ArrayList<>();
        JsonNode topSongs = root.path("topSongs");
        if (topSongs.isArray()) for (JsonNode n : topSongs) songs.add(jioSongItem(n));
        out.put("topSongs", songs);
        List<Map<String, Object>> albums = new ArrayList<>();
        JsonNode topAlbums = root.path("topAlbums");
        if (topAlbums.isArray()) for (JsonNode n : topAlbums) albums.add(jioAlbumItem(n));
        out.put("topAlbums", albums);
        return out;
    }

    public Map<String, Object> jiosaavnTrending(int limit) {
        JsonNode root = jio("content.getTrending");
        List<Map<String, Object>> items = new ArrayList<>();
        if (root.isArray()) {
            for (JsonNode n : root) {
                if (items.size() >= limit) break;
                String type = text(n, "type");
                if ("playlist".equals(type)) items.add(jioPlaylistItem(n)); else items.add(jioAlbumItem(n));
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("provider", "jiosaavn");
        out.put("count", items.size());
        out.put("items", items);
        return out;
    }

    /** Direct audio URL for JioSaavn. Requires a configured licensed gateway base (SAAVAN_SAAVN_API_BASE). */
    public String resolveJiosaavnStream(String id) {
        if (saavnBase.isBlank()) return null;
        try {
            JsonNode root = getJson(saavnBase + "/songs/" + enc(id));
            JsonNode data = root.path("data");
            JsonNode song = data.isArray() && data.size() > 0 ? data.get(0) : data;
            JsonNode downloads = song.path("downloadUrl");
            if (downloads.isArray() && downloads.size() > 0) {
                for (int i = downloads.size() - 1; i >= 0; i--) {
                    String url = text(downloads.get(i), "url");
                    if (!url.isBlank()) return url;
                }
            }
        } catch (Exception e) {
            log.warn("JioSaavn gateway stream resolve failed: {}", e.getMessage());
        }
        return null;
    }

    public List<Map<String, Object>> searchJiosaavnPodcasts(String query, int limit) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (saavnBase.isBlank()) return out;
        try {
            JsonNode root = getJson(saavnBase + "/search?query=" + enc(query) + "&limit=" + limit);
            JsonNode podcasts = root.path("data").path("podcasts");
            if (podcasts.isArray()) {
                for (JsonNode n : podcasts) {
                    Map<String, Object> item = baseItem("jiosaavn", text(n, "id"), text(n, "name"));
                    item.put("publisher", joinArtists(n.path("artists").path("primary"), ""));
                    item.put("artworkUrl", imageUrl(n.path("image")));
                    item.put("category", text(n, "language"));
                    item.put("description", text(n, "description"));
                    item.put("streamType", "external");
                    out.add(item);
                }
            }
        } catch (Exception e) {
            log.warn("JioSaavn podcast search failed: {}", e.getMessage());
        }
        return out;
    }

    private Map<String, Object> jioSongItem(JsonNode n) {
        String id = text(n, "id");
        JsonNode mi = n.path("more_info");
        String title = text(n, "title");
        if (title.isBlank()) title = text(n, "song");
        Map<String, Object> item = baseItem("jiosaavn", id, title);
        String artist = joinArtists(mi.path("artistMap").path("primary_artists"), "");
        if (artist.isBlank()) artist = text(mi, "music");
        if (artist.isBlank()) artist = text(n, "subtitle");
        item.put("kind", "song");
        item.put("artist", artist);
        item.put("album", text(mi, "album"));
        item.put("artworkUrl", hiRes(text(n, "image")));
        item.put("durationSeconds", parseDuration(mi.path("duration").asText(text(n, "duration"))));
        item.put("language", text(n, "language"));
        item.put("year", text(n, "year"));
        boolean gateway = !saavnBase.isBlank();
        item.put("streamType", gateway ? "direct" : "external");
        item.put("streamUrl", gateway ? "/api/catalog/songs/jiosaavn/" + enc(id) + "/stream" : null);
        item.put("webUrl", text(n, "perma_url"));
        return item;
    }

    private Map<String, Object> jioAlbumItem(JsonNode n) {
        String id = text(n, "id");
        Map<String, Object> item = baseItem("jiosaavn", id, text(n, "title"));
        item.put("kind", "album");
        String artist = joinArtists(n.path("more_info").path("artistMap").path("primary_artists"), "");
        if (artist.isBlank()) artist = text(n, "subtitle");
        item.put("artist", artist);
        item.put("artworkUrl", hiRes(text(n, "image")));
        item.put("year", text(n, "year"));
        item.put("language", text(n, "language"));
        item.put("songCount", n.path("more_info").path("song_count").asInt(0));
        item.put("streamType", "collection");
        item.put("webUrl", text(n, "perma_url"));
        return item;
    }

    private Map<String, Object> jioArtistItem(JsonNode n) {
        String id = text(n, "id");
        if (id.isBlank()) id = text(n, "artistId");
        Map<String, Object> item = baseItem("jiosaavn", id, text(n, "name"));
        item.put("kind", "artist");
        item.put("artworkUrl", text(n, "image"));
        item.put("role", text(n, "role"));
        item.put("streamType", "collection");
        item.put("webUrl", text(n, "perma_url"));
        return item;
    }

    private Map<String, Object> jioPlaylistItem(JsonNode n) {
        Map<String, Object> item = baseItem("jiosaavn", text(n, "id"), text(n, "title"));
        item.put("kind", "playlist");
        item.put("publisher", text(n, "subtitle"));
        item.put("artworkUrl", hiRes(text(n, "image")));
        item.put("streamType", "collection");
        item.put("webUrl", text(n, "perma_url"));
        return item;
    }

    // =====================================================================
    // Spotify (official Web API)
    // =====================================================================

    public Map<String, Object> searchSpotifyPaged(String query, String type, int page, int limit) {
        Map<String, Object> out = new LinkedHashMap<>();
        String t = type == null ? "track" : type.toLowerCase();
        if (!List.of("track", "album", "artist", "playlist").contains(t)) t = "track";
        out.put("provider", "spotify");
        out.put("type", t);
        out.put("query", query);
        out.put("page", Math.max(1, page));
        List<Map<String, Object>> items = new ArrayList<>();
        String token = spotifyToken();
        if (token != null) {
            int offset = (Math.max(1, page) - 1) * limit;
            try {
                JsonNode root = getJsonWithBearer("https://api.spotify.com/v1/search?type=" + t + "&limit=" + limit + "&offset=" + offset + "&market=IN&q=" + enc(query), token);
                String key = t.equals("track") ? "tracks" : t + "s";
                JsonNode container = root.path(key);
                JsonNode arr = container.path("items");
                if (arr.isArray()) {
                    for (JsonNode n : arr) {
                        Map<String, Object> item = switch (t) {
                            case "album" -> spotifyAlbumItem(n);
                            case "artist" -> spotifyArtistItem(n);
                            case "playlist" -> spotifyPlaylistItem(n);
                            default -> spotifyTrackItem(n);
                        };
                        if (item != null) items.add(item);
                    }
                }
                out.put("total", container.path("total").asInt(0));
            } catch (Exception e) {
                log.warn("Spotify {} search failed: {}", t, e.getMessage());
                out.put("error", "Spotify request failed");
            }
        } else {
            out.put("error", "Spotify keys not configured on server");
        }
        out.put("count", items.size());
        out.put("items", items);
        return out;
    }

    public List<Map<String, Object>> searchSpotify(String query, int limit) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (Object o : (List<?>) searchSpotifyPaged(query, "track", 1, limit).getOrDefault("items", List.of())) {
            if (o instanceof Map<?, ?> m) items.add(castMap(m));
        }
        return items;
    }

    public Map<String, Object> spotifyTrackDetails(String id) {
        String token = spotifyToken();
        if (token == null) return null;
        try {
            JsonNode n = getJsonWithBearer("https://api.spotify.com/v1/tracks/" + enc(id) + "?market=IN", token);
            return spotifyTrackItem(n);
        } catch (Exception e) {
            log.warn("Spotify track fetch failed: {}", e.getMessage());
            return null;
        }
    }

    public Map<String, Object> spotifyAlbumDetails(String id) {
        String token = spotifyToken();
        if (token == null) return null;
        try {
            JsonNode n = getJsonWithBearer("https://api.spotify.com/v1/albums/" + enc(id) + "?market=IN", token);
            Map<String, Object> out = spotifyAlbumItem(n);
            if (out == null) return null;
            List<Map<String, Object>> tracks = new ArrayList<>();
            for (JsonNode t : n.path("tracks").path("items")) {
                Map<String, Object> item = spotifyTrackItem(t, n);
                if (item != null) tracks.add(item);
            }
            out.put("tracks", tracks);
            return out;
        } catch (Exception e) {
            log.warn("Spotify album fetch failed: {}", e.getMessage());
            return null;
        }
    }

    public Map<String, Object> spotifyArtistDetails(String id) {
        String token = spotifyToken();
        if (token == null) return null;
        try {
            JsonNode n = getJsonWithBearer("https://api.spotify.com/v1/artists/" + enc(id), token);
            Map<String, Object> out = spotifyArtistItem(n);
            if (out == null) return null;
            JsonNode top = getJsonWithBearer("https://api.spotify.com/v1/artists/" + enc(id) + "/top-tracks?market=IN", token);
            List<Map<String, Object>> tracks = new ArrayList<>();
            for (JsonNode t : top.path("tracks")) {
                Map<String, Object> item = spotifyTrackItem(t);
                if (item != null) tracks.add(item);
            }
            out.put("topTracks", tracks);
            return out;
        } catch (Exception e) {
            log.warn("Spotify artist fetch failed: {}", e.getMessage());
            return null;
        }
    }

    public Map<String, Object> spotifyNewReleases(int limit) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("provider", "spotify");
        List<Map<String, Object>> items = new ArrayList<>();
        String token = spotifyToken();
        if (token != null) {
            try {
                JsonNode root = getJsonWithBearer("https://api.spotify.com/v1/browse/new-releases?country=IN&limit=" + limit, token);
                for (JsonNode n : root.path("albums").path("items")) {
                    Map<String, Object> item = spotifyAlbumItem(n);
                    if (item != null) items.add(item);
                }
            } catch (Exception e) {
                log.warn("Spotify new releases failed: {}", e.getMessage());
                out.put("error", "Spotify request failed");
            }
        } else {
            out.put("error", "Spotify keys not configured on server");
        }
        out.put("count", items.size());
        out.put("items", items);
        return out;
    }

    private final Map<String, Map<String, Object>> spotifyMatchCache = new ConcurrentHashMap<>();

    /**
     * Finds the same song on YouTube for a Spotify track (title + artist search, official Data API).
     * The match plays in the embedded YouTube player; no Spotify audio is used.
     */
    public Map<String, Object> spotifyYouTubeMatch(String spotifyId) {
        Map<String, Object> cached = spotifyMatchCache.get(spotifyId);
        if (cached != null) return cached;
        Map<String, Object> track = spotifyTrackDetails(spotifyId);
        if (track == null) return null;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("spotifyId", spotifyId);
        out.put("spotifyTitle", track.get("title"));
        out.put("spotifyArtist", track.get("artist"));
        out.put("spotifyWebUrl", track.get("webUrl"));
        if (youtubeKey.isBlank()) {
            out.put("error", "SAAVAN_YOUTUBE_API_KEY not configured on server");
            out.put("streamType", "external");
            out.put("webUrl", track.get("webUrl"));
            return out;
        }
        String q = String.valueOf(track.get("title")) + " " + String.valueOf(track.get("artist")) + " audio song";
        List<Map<String, Object>> matches = searchYouTube(q, 1);
        if (matches.isEmpty()) {
            out.put("error", "no YouTube match found");
            out.put("streamType", "external");
            out.put("webUrl", track.get("webUrl"));
        } else {
            Map<String, Object> v = matches.get(0);
            out.putAll(v);
            out.put("source", "youtube");
            out.put("kind", "video");
            out.put("youtubeId", v.get("id"));
            out.put("spotifyId", spotifyId);
            out.put("streamType", "embed");
        }
        if (spotifyMatchCache.size() > 1000) spotifyMatchCache.clear();
        spotifyMatchCache.put(spotifyId, out);
        return out;
    }

    /** Raw Spotify track map (kept for the old stream endpoint contract). */
    public Map<String, Object> spotifyTrack(String id) {
        String token = spotifyToken();
        if (token == null) return null;
        try {
            return mapper.readValue(getJsonWithBearer("https://api.spotify.com/v1/tracks/" + enc(id) + "?market=IN", token).toString(), Map.class);
        } catch (Exception e) {
            log.warn("Spotify track fetch failed: {}", e.getMessage());
            return null;
        }
    }

    private Map<String, Object> spotifyTrackItem(JsonNode n) {
        return spotifyTrackItem(n, n.path("album"));
    }

    private Map<String, Object> spotifyTrackItem(JsonNode n, JsonNode albumNode) {
        String id = text(n, "id");
        if (id.isBlank()) return null;
        Map<String, Object> item = baseItem("spotify", id, text(n, "name"));
        item.put("kind", "song");
        item.put("artist", joinArtists(n.path("artists"), "Unknown artist"));
        if (item.get("artist").toString().isBlank()) item.put("artist", joinArtists(albumNode.path("artists"), "Unknown artist"));
        String albumName = text(albumNode, "name");
        item.put("album", albumName);
        JsonNode images = albumNode.path("images");
        item.put("artworkUrl", images.isArray() && images.size() > 0 ? text(images.get(0), "url") : null);
        item.put("durationSeconds", n.path("duration_ms").asInt(0) / 1000);
        // No 30s preview. Playback is matched to the same song on YouTube (embedded player).
        item.put("streamType", "youtube-match");
        item.put("streamUrl", null);
        item.put("explicit", n.path("explicit").asBoolean(false));
        item.put("webUrl", text(n.path("external_urls"), "spotify"));
        return item;
    }

    private Map<String, Object> spotifyAlbumItem(JsonNode n) {
        String id = text(n, "id");
        if (id.isBlank()) return null;
        Map<String, Object> item = baseItem("spotify", id, text(n, "name"));
        item.put("kind", "album");
        item.put("artist", joinArtists(n.path("artists"), "Unknown artist"));
        JsonNode images = n.path("images");
        item.put("artworkUrl", images.isArray() && images.size() > 0 ? text(images.get(0), "url") : null);
        item.put("releaseDate", text(n, "release_date"));
        item.put("songCount", n.path("total_tracks").asInt(0));
        item.put("streamType", "collection");
        item.put("webUrl", text(n.path("external_urls"), "spotify"));
        return item;
    }

    private Map<String, Object> spotifyArtistItem(JsonNode n) {
        String id = text(n, "id");
        if (id.isBlank()) return null;
        Map<String, Object> item = baseItem("spotify", id, text(n, "name"));
        item.put("kind", "artist");
        JsonNode images = n.path("images");
        item.put("artworkUrl", images.isArray() && images.size() > 0 ? text(images.get(0), "url") : null);
        List<String> genres = new ArrayList<>();
        for (JsonNode g : n.path("genres")) genres.add(g.asText());
        item.put("genres", genres);
        item.put("followerCount", n.path("followers").path("total").asInt(0));
        item.put("streamType", "collection");
        item.put("webUrl", text(n.path("external_urls"), "spotify"));
        return item;
    }

    private Map<String, Object> spotifyPlaylistItem(JsonNode n) {
        String id = text(n, "id");
        if (id.isBlank()) return null;
        Map<String, Object> item = baseItem("spotify", id, text(n, "name"));
        item.put("kind", "playlist");
        item.put("publisher", text(n.path("owner"), "display_name"));
        JsonNode images = n.path("images");
        item.put("artworkUrl", images.isArray() && images.size() > 0 ? text(images.get(0), "url") : null);
        item.put("songCount", n.path("tracks").path("total").asInt(0));
        item.put("streamType", "collection");
        item.put("webUrl", text(n.path("external_urls"), "spotify"));
        return item;
    }

    private String spotifyToken() {
        if (spotifyClientId.isBlank() || spotifySecret.isBlank()) return null;
        if (spotifyToken != null && Instant.now().getEpochSecond() < spotifyTokenExpiry - 60) return spotifyToken;
        try {
            String basic = Base64.getEncoder().encodeToString((spotifyClientId + ":" + spotifySecret).getBytes(StandardCharsets.UTF_8));
            HttpRequest req = HttpRequest.newBuilder(URI.create("https://accounts.spotify.com/api/token"))
                .timeout(Duration.ofSeconds(8))
                .header("Authorization", "Basic " + basic)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("grant_type=client_credentials"))
                .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() / 100 != 2) {
                log.warn("Spotify token failed with status {}", res.statusCode());
                return null;
            }
            JsonNode node = mapper.readTree(res.body());
            spotifyToken = node.path("access_token").asText(null);
            spotifyTokenExpiry = Instant.now().getEpochSecond() + node.path("expires_in").asLong(3600);
            return spotifyToken;
        } catch (Exception e) {
            log.warn("Spotify token request failed: {}", e.getMessage());
            return null;
        }
    }

    // =====================================================================
    // YouTube (official Data API v3: metadata + embedded player only)
    // =====================================================================

    public Map<String, Object> searchYouTubePaged(String query, String type, int page, int limit, String order, boolean musicOnly) {
        Map<String, Object> out = new LinkedHashMap<>();
        String t = type == null ? "video" : type.toLowerCase();
        if (!List.of("video", "playlist", "channel").contains(t)) t = "video";
        String ord = order == null || order.isBlank() ? "relevance" : order.toLowerCase();
        if (!List.of("relevance", "viewCount", "date", "rating", "title").contains(ord)) ord = "relevance";
        out.put("provider", "youtube");
        out.put("type", t);
        out.put("query", query);
        out.put("page", Math.max(1, page));
        List<Map<String, Object>> items = new ArrayList<>();
        if (youtubeKey.isBlank()) {
            out.put("error", "SAAVAN_YOUTUBE_API_KEY not configured on server");
            out.put("count", 0);
            out.put("items", items);
            return out;
        }
        try {
            String pageToken = null;
            JsonNode root = null;
            for (int p = 1; p <= Math.max(1, Math.min(page, 10)); p++) {
                String url = "https://www.googleapis.com/youtube/v3/search?part=snippet&type=" + t
                    + "&maxResults=" + limit + "&order=" + ord + "&regionCode=IN&q=" + enc(query)
                    + ("video".equals(t) && musicOnly ? "&videoCategoryId=10" : "")
                    + (pageToken == null ? "" : "&pageToken=" + enc(pageToken))
                    + "&key=" + enc(youtubeKey);
                root = getJson(url);
                pageToken = text(root, "nextPageToken");
                if (pageToken.isBlank()) break;
            }
            JsonNode arr = root == null ? null : root.path("items");
            if (arr != null && arr.isArray()) {
                for (JsonNode n : arr) {
                    Map<String, Object> item = youtubeSearchItem(n, t);
                    if (item != null) items.add(item);
                }
            }
            out.put("totalResults", root == null ? 0 : root.path("pageInfo").path("totalResults").asInt(0));
            out.put("nextPageToken", pageToken == null || pageToken.isBlank() ? null : pageToken);
        } catch (Exception e) {
            log.warn("YouTube search failed: {}", e.getMessage());
            out.put("error", "YouTube request failed");
        }
        out.put("count", items.size());
        out.put("items", items);
        return out;
    }

    public List<Map<String, Object>> searchYouTube(String query, int limit) {
        List<Map<String, Object>> items = new ArrayList<>();
        Object raw = searchYouTubePaged(query, "video", 1, Math.max(1, Math.min(limit, 50)), "relevance", false).get("items");
        if (raw instanceof List<?> l) for (Object o : l) if (o instanceof Map<?, ?> m) items.add(castMap(m));
        return items;
    }

    /** Video details: title, channel, duration, views, thumbnail, embed URL. */
    public Map<String, Object> youtubeVideo(String id) {
        if (youtubeKey.isBlank()) return null;
        try {
            JsonNode root = getJson("https://www.googleapis.com/youtube/v3/videos?part=snippet,contentDetails,statistics&id="
                + enc(id) + "&key=" + enc(youtubeKey));
            JsonNode arr = root.path("items");
            if (!arr.isArray() || arr.isEmpty()) return null;
            return youtubeVideoItem(arr.get(0));
        } catch (Exception e) {
            log.warn("YouTube video fetch failed: {}", e.getMessage());
            return null;
        }
    }

    /** Playlist with up to 50 videos. */
    public Map<String, Object> youtubePlaylist(String id) {
        if (youtubeKey.isBlank()) return null;
        try {
            JsonNode meta = getJson("https://www.googleapis.com/youtube/v3/playlists?part=snippet,contentDetails&id="
                + enc(id) + "&key=" + enc(youtubeKey));
            JsonNode mItems = meta.path("items");
            if (!mItems.isArray() || mItems.isEmpty()) return null;
            JsonNode p = mItems.get(0);
            JsonNode s = p.path("snippet");
            Map<String, Object> out = baseItem("youtube", id, text(s, "title"));
            out.put("kind", "playlist");
            out.put("publisher", text(s, "channelTitle"));
            out.put("description", text(s, "description"));
            out.put("artworkUrl", text(s.path("thumbnails").path("high"), "url"));
            out.put("publishedAt", text(s, "publishedAt"));
            out.put("songCount", p.path("contentDetails").path("itemCount").asInt(0));
            out.put("streamType", "collection");
            out.put("webUrl", "https://www.youtube.com/playlist?list=" + id);
            JsonNode items = getJson("https://www.googleapis.com/youtube/v3/playlistItems?part=snippet,contentDetails&maxResults=50&playlistId="
                + enc(id) + "&key=" + enc(youtubeKey));
            List<Map<String, Object>> videos = new ArrayList<>();
            for (JsonNode n : items.path("items")) {
                String vid = text(n.path("contentDetails"), "videoId");
                if (vid.isBlank()) continue;
                JsonNode sn = n.path("snippet");
                Map<String, Object> v = baseItem("youtube", vid, text(sn, "title"));
                v.put("kind", "video");
                v.put("artist", text(sn, "videoOwnerChannelTitle"));
                if (String.valueOf(v.get("artist")).isBlank()) v.put("artist", text(sn, "channelTitle"));
                v.put("artworkUrl", text(sn.path("thumbnails").path("high"), "url"));
                v.put("durationSeconds", 0);
                v.put("streamType", "embed");
                v.put("embedUrl", "https://www.youtube.com/embed/" + vid + "?playsinline=1");
                v.put("webUrl", "https://www.youtube.com/watch?v=" + vid);
                videos.add(v);
            }
            out.put("videos", videos);
            return out;
        } catch (Exception e) {
            log.warn("YouTube playlist fetch failed: {}", e.getMessage());
            return null;
        }
    }

    /** Trending music videos (chart=mostPopular, videoCategoryId=10). */
    public Map<String, Object> youtubeTrendingMusic(int limit, String region) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("provider", "youtube");
        List<Map<String, Object>> items = new ArrayList<>();
        if (youtubeKey.isBlank()) {
            out.put("error", "SAAVAN_YOUTUBE_API_KEY not configured on server");
            out.put("count", 0);
            out.put("items", items);
            return out;
        }
        String rc = region == null || region.isBlank() ? "IN" : region.toUpperCase();
        try {
            JsonNode root = getJson("https://www.googleapis.com/youtube/v3/videos?part=snippet,contentDetails,statistics&chart=mostPopular&videoCategoryId=10&regionCode="
                + enc(rc) + "&maxResults=" + limit + "&key=" + enc(youtubeKey));
            for (JsonNode n : root.path("items")) {
                Map<String, Object> item = youtubeVideoItem(n);
                if (item != null) items.add(item);
            }
        } catch (Exception e) {
            log.warn("YouTube trending failed: {}", e.getMessage());
            out.put("error", "YouTube request failed");
        }
        out.put("region", rc);
        out.put("count", items.size());
        out.put("items", items);
        return out;
    }

    private Map<String, Object> youtubeSearchItem(JsonNode n, String type) {
        JsonNode s = n.path("snippet");
        JsonNode idNode = n.path("id");
        if ("video".equals(type)) {
            String id = text(idNode, "videoId");
            if (id.isBlank()) return null;
            Map<String, Object> item = baseItem("youtube", id, text(s, "title"));
            item.put("kind", "video");
            item.put("artist", text(s, "channelTitle"));
            item.put("artworkUrl", youtubeThumb(s));
            item.put("durationSeconds", 0);
            item.put("publishedAt", text(s, "publishedAt"));
            item.put("streamType", "embed");
            item.put("embedUrl", "https://www.youtube.com/embed/" + id + "?playsinline=1");
            item.put("webUrl", "https://www.youtube.com/watch?v=" + id);
            return item;
        }
        if ("playlist".equals(type)) {
            String id = text(idNode, "playlistId");
            if (id.isBlank()) return null;
            Map<String, Object> item = baseItem("youtube", id, text(s, "title"));
            item.put("kind", "playlist");
            item.put("publisher", text(s, "channelTitle"));
            item.put("artworkUrl", youtubeThumb(s));
            item.put("publishedAt", text(s, "publishedAt"));
            item.put("streamType", "collection");
            item.put("webUrl", "https://www.youtube.com/playlist?list=" + id);
            return item;
        }
        String id = text(idNode, "channelId");
        if (id.isBlank()) return null;
        Map<String, Object> item = baseItem("youtube", id, text(s, "title"));
        item.put("kind", "channel");
        item.put("artworkUrl", youtubeThumb(s));
        item.put("streamType", "collection");
        item.put("webUrl", "https://www.youtube.com/channel/" + id);
        return item;
    }

    private Map<String, Object> youtubeVideoItem(JsonNode n) {
        String id = text(n, "id");
        if (id.isBlank()) return null;
        JsonNode s = n.path("snippet");
        Map<String, Object> item = baseItem("youtube", id, text(s, "title"));
        item.put("kind", "video");
        item.put("artist", text(s, "channelTitle"));
        item.put("artworkUrl", youtubeThumb(s));
        item.put("durationSeconds", parseIsoDuration(text(n.path("contentDetails"), "duration")));
        item.put("viewCount", n.path("statistics").path("viewCount").asLong(0));
        item.put("publishedAt", text(s, "publishedAt"));
        item.put("streamType", "embed");
        item.put("embedUrl", "https://www.youtube.com/embed/" + id + "?playsinline=1");
        item.put("webUrl", "https://www.youtube.com/watch?v=" + id);
        return item;
    }

    private String youtubeThumb(JsonNode snippet) {
        JsonNode thumbs = snippet.path("thumbnails");
        String url = text(thumbs.path("high"), "url");
        if (url.isBlank()) url = text(thumbs.path("medium"), "url");
        if (url.isBlank()) url = text(thumbs.path("default"), "url");
        return url;
    }

    private int parseIsoDuration(String iso) {
        if (iso == null || iso.isBlank()) return 0;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("PT(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?").matcher(iso);
        if (!m.matches()) return 0;
        int h = m.group(1) == null ? 0 : Integer.parseInt(m.group(1));
        int mi = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        int s = m.group(3) == null ? 0 : Integer.parseInt(m.group(3));
        return h * 3600 + mi * 60 + s;
    }

    public List<Map<String, Object>> searchYouTubePodcasts(String query, int limit) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> item : searchYouTube(query + " podcast", limit)) {
            item.put("publisher", item.get("artist"));
            item.put("kind", "podcast");
            out.add(item);
        }
        return out;
    }

    // =====================================================================
    // Podcasts (iTunes Search API, free, no key)
    // =====================================================================

    /** Curated world top podcasters, in chart order (matches the Saavan Top 50 design). */
    private static final String[] TOP_PODCAST_SHOWS = {
        "Figuring Out", "The Joe Rogan Experience", "Huberman Lab", "The Diary Of A CEO",
        "The Ranveer Show", "Lex Fridman Podcast", "WTF is with Nikhil Kamath",
        "Call Her Daddy", "On Purpose with Jay Shetty", "All-In Podcast"
    };
    private static final long TOP_PODCAST_TTL_MS = 6L * 60 * 60 * 1000;
    private static volatile List<Map<String, Object>> topPodcastCache;
    private static volatile long topPodcastCacheAt;

    /**
     * World Top 50 podcasts: curated top 10 resolved with real iTunes feed ids (so episodes play),
     * then filled up to 50 with real iTunes podcast results. Cached for 6 hours.
     */
    public List<Map<String, Object>> topItunesPodcasts(int limit) {
        long now = System.currentTimeMillis();
        List<Map<String, Object>> cache = topPodcastCache;
        if (cache == null || now - topPodcastCacheAt > TOP_PODCAST_TTL_MS) {
            synchronized (this) {
                cache = topPodcastCache;
                if (cache == null || now - topPodcastCacheAt > TOP_PODCAST_TTL_MS) {
                    List<Map<String, Object>> built = new ArrayList<>();
                    Set<String> seen = new HashSet<>();
                    for (String show : TOP_PODCAST_SHOWS) {
                        List<Map<String, Object>> res = searchItunesPodcasts(show, 1);
                        if (!res.isEmpty()) {
                            Map<String, Object> item = res.get(0);
                            String title = String.valueOf(item.get("title")).trim().toLowerCase(Locale.ROOT);
                            if (seen.add(title)) built.add(item);
                        }
                    }
                    String[] fillQueries = {"podcast", "top podcasts", "news podcast", "comedy podcast"};
                    for (String q : fillQueries) {
                        if (built.size() >= 50) break;
                        for (Map<String, Object> item : searchItunesPodcasts(q, 50)) {
                            if (built.size() >= 50) break;
                            String title = String.valueOf(item.get("title")).trim().toLowerCase(Locale.ROOT);
                            if (seen.add(title)) built.add(item);
                        }
                    }
                    topPodcastCache = built;
                    topPodcastCacheAt = System.currentTimeMillis();
                    cache = built;
                }
            }
        }
        int n = Math.max(1, Math.min(limit, cache.size()));
        return new ArrayList<>(cache.subList(0, n));
    }

    public List<Map<String, Object>> searchItunesPodcasts(String query, int limit) {
        List<Map<String, Object>> out = new ArrayList<>();
        try {
            String q = query == null || query.isBlank() ? "top podcasts" : query;
            JsonNode root = getJson("https://itunes.apple.com/search?media=podcast&entity=podcast&limit=" + limit + "&term=" + enc(q));
            JsonNode results = root.path("results");
            if (!results.isArray()) return out;
            for (JsonNode n : results) {
                String id = text(n, "collectionId");
                if (id.isBlank()) continue;
                Map<String, Object> item = baseItem("itunes", id, text(n, "collectionName"));
                item.put("kind", "podcast");
                item.put("publisher", text(n, "artistName"));
                item.put("artworkUrl", text(n, "artworkUrl600"));
                item.put("category", text(n, "primaryGenreName"));
                item.put("feedUrl", text(n, "feedUrl"));
                item.put("episodeCount", n.path("trackCount").asInt(0));
                item.put("streamType", "rss");
                out.add(item);
            }
        } catch (Exception e) {
            log.warn("iTunes podcast search failed: {}", e.getMessage());
        }
        return out;
    }

    public List<Map<String, Object>> itunesEpisodes(String collectionId, int limit) {
        List<Map<String, Object>> out = new ArrayList<>();
        try {
            JsonNode root = getJson("https://itunes.apple.com/lookup?id=" + enc(collectionId) + "&entity=podcastEpisode&limit=" + limit);
            JsonNode results = root.path("results");
            if (!results.isArray()) return out;
            for (JsonNode n : results) {
                if (!"podcastEpisode".equals(text(n, "kind")) && !"podcast-episode".equals(text(n, "wrapperType"))) continue;
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", text(n, "trackId"));
                item.put("title", text(n, "trackName"));
                item.put("description", text(n, "description"));
                item.put("audioUrl", n.hasNonNull("episodeUrl") ? n.get("episodeUrl").asText() : null);
                item.put("durationSeconds", n.path("trackTimeMillis").asInt(0) / 1000);
                item.put("publishedAt", text(n, "releaseDate"));
                item.put("artworkUrl", text(n, "artworkUrl160"));
                out.add(item);
            }
        } catch (Exception e) {
            log.warn("iTunes episodes failed: {}", e.getMessage());
        }
        return out;
    }

    // =====================================================================
    // helpers
    // =====================================================================

    @SuppressWarnings("unchecked")
    private Map<String, Object> castMap(Map<?, ?> m) {
        return (Map<String, Object>) m;
    }

    private Map<String, Object> baseItem(String source, String id, String title) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("source", source);
        item.put("id", id);
        item.put("title", title);
        return item;
    }

    private int parseDuration(String raw) {
        try {
            return Integer.parseInt(raw == null ? "0" : raw.trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private String hiRes(String imageUrl) {
        if (imageUrl == null || imageUrl.isBlank()) return imageUrl;
        return imageUrl.replace("-150x150.", "-500x500.").replace("-50x50.", "-500x500.");
    }

    private String joinArtists(JsonNode arr, String fallback) {
        if (arr == null || !arr.isArray() || arr.isEmpty()) return fallback;
        List<String> names = new ArrayList<>();
        for (JsonNode a : arr) {
            String name = text(a, "name");
            if (!name.isBlank()) names.add(name);
        }
        return names.isEmpty() ? fallback : String.join(", ", names);
    }

    private String imageUrl(JsonNode images) {
        if (images == null || !images.isArray() || images.isEmpty()) return null;
        JsonNode last = images.get(images.size() - 1);
        return text(last, "url");
    }

    private String text(JsonNode n, String field) {
        if (n == null || !n.hasNonNull(field)) return "";
        return n.get(field).asText("").trim();
    }

    private JsonNode getJson(String url) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(8))
            .header("Accept", "application/json")
            .GET().build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() / 100 != 2) throw new IllegalStateException("HTTP " + res.statusCode());
        return mapper.readTree(res.body());
    }

    private JsonNode getJsonWithBearer(String url, String token) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(8))
            .header("Accept", "application/json")
            .header("Authorization", "Bearer " + token)
            .GET().build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() / 100 != 2) throw new IllegalStateException("HTTP " + res.statusCode());
        return mapper.readTree(res.body());
    }

    private static String enc(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8);
    }

    public String saavnBase() {
        return saavnBase;
    }
}
