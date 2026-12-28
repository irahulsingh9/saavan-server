package com.saavan.server.spring.admin;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestTemplate;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

import java.time.Duration;
import java.util.*;

@RestController
@RequestMapping("/api/assistant")
public class AssistantController {

    private static final String AI_SERVICE_URL = System.getenv().getOrDefault("SAAVAN_AI_URL", "").trim();
    private static final String AI_API_KEY = System.getenv().getOrDefault("SAAVAN_AI_API_KEY", System.getenv().getOrDefault("OPENAI_API_KEY", "")).trim();
    private static final String AI_MODEL = System.getenv().getOrDefault("SAAVAN_AI_MODEL", "gpt-4o-mini").trim();
    // OpenAI by default when an API key is present and no custom base URL is set.
    private static final String AI_BASE_URL = !AI_SERVICE_URL.isEmpty() ? AI_SERVICE_URL : (AI_API_KEY.isEmpty() ? "" : "https://api.openai.com");
    static {
        System.out.println("[saavan-assistant] AI base=" + AI_BASE_URL + " model=" + AI_MODEL + " keyPresent=" + (!AI_API_KEY.isEmpty()));
    }
    private static final String SYSTEM_PROMPT = "You are Saavan Assistant, the official support assistant for Saavan Music (a self-hosted music server and Android app). " +
        "Be friendly, clear, and practical. Help users with app login/OTP, music playback, playlists, favorites, downloads, settings, profile, privacy, troubleshooting, admin dashboard, website, and server setup. " +
        "If a question is outside Saavan, still answer helpfully and politely, then suggest how it relates to Saavan when relevant. " +
        "Never ask for passwords, OTPs, admin keys, or secret tokens. Do not invent private user data. Keep answers concise but complete.";

    private final RestTemplate restTemplate = createRestTemplate();

    private static RestTemplate createRestTemplate() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) Duration.ofSeconds(10).toMillis());
        factory.setReadTimeout((int) Duration.ofSeconds(25).toMillis());
        return new RestTemplate(factory);
    }

    private static String completionsUrl(String base) {
        String trimmed = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        if (trimmed.endsWith("/chat/completions")) return trimmed;
        if (trimmed.endsWith("/v1")) return trimmed + "/chat/completions";
        return trimmed + "/v1/chat/completions";
    }

    @PostMapping("/chat")
    public Map<String, Object> chat(@RequestBody Map<String, String> body) {
        String message = body == null ? "" : body.getOrDefault("message", "").trim();
        if (message.length() > 1000) message = message.substring(0, 1000);
        String reply = null;
        String mode = "rules";

        // Try LLM service if configured (OpenAI-compatible /v1/chat/completions).
        if (!AI_BASE_URL.isEmpty()) {
            String url = "";
            try {
                Map<String, Object> llmBody = new LinkedHashMap<>();
                llmBody.put("model", AI_MODEL);
                llmBody.put("messages", List.of(
                    Map.of("role", "system", "content", SYSTEM_PROMPT),
                    Map.of("role", "user", "content", message)
                ));
                llmBody.put("max_tokens", 350);
                llmBody.put("temperature", 0.4);

                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);
                if (!AI_API_KEY.isEmpty()) {
                    headers.setBearerAuth(AI_API_KEY);
                }
                HttpEntity<Map<String, Object>> entity = new HttpEntity<>(llmBody, headers);
                url = completionsUrl(AI_BASE_URL);
                ResponseEntity<Map> response = restTemplate.postForEntity(url, entity, Map.class);
                if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                    Object choicesObj = response.getBody().get("choices");
                    if (choicesObj instanceof List<?> choices && !choices.isEmpty()) {
                        Object first = choices.get(0);
                        if (first instanceof Map<?, ?> choice) {
                            Object msgObj = choice.get("message");
                            if (msgObj instanceof Map<?, ?> msgMap) {
                                Object content = msgMap.get("content");
                                if (content != null) reply = String.valueOf(content).trim();
                            }
                        }
                    }
                }
                if (reply != null && !reply.isBlank()) mode = "ai";
            } catch (Exception e) {
                System.err.println("[saavan-assistant] AI request failed (" + url + "): "
                    + e.getClass().getSimpleName() + ": " + e.getMessage());
                // Fall through to rule-based response.
            }
        }

        if (reply == null || reply.isBlank()) {
            reply = respond(message.toLowerCase().trim());
        }

        return Map.of("reply", reply, "assistant", "Saavan Virtual Assistant", "mode", mode);
    }

    @GetMapping("/topics")
    public Map<String, Object> topics() {
        return Map.of(
            "topics", List.of(
                "Music & Playback", "Playlists", "Favorites & Library", "Account & Profile",
                "Settings & Quality", "Search", "Privacy & Data", "Troubleshooting",
                "App Navigation", "Offline Downloads", "Subscription", "Developer Info"
            ),
            "faqs", List.of(
                Map.of("q", "How do I play music?", "a", "Tap any track in the list. Tap the play button to start. Use next/previous to navigate."),
                Map.of("q", "How do I create a playlist?", "a", "Go to Library → Create Playlist. Give it a name, then add tracks."),
                Map.of("q", "How do I like a song?", "a", "Tap the heart icon next to any track. Liked songs appear in your Library."),
                Map.of("q", "How do I search for music?", "a", "Use the search bar at the top of the tracks screen. Search by title, artist, or album."),
                Map.of("q", "How do I change audio quality?", "a", "Go to Settings → Streaming Quality. Choose Lossless, High, or Normal."),
                Map.of("q", "How do I delete my account?", "a", "Go to Profile → Delete Account. This permanently removes all your data."),
                Map.of("q", "Is my data private?", "a", "Yes. Saavan stores your data on your own server. No third-party tracking or analytics."),
                Map.of("q", "Who made Saavan?", "a", "Saavan is built by Rahul Singh. It's open source under MIT license."),
                Map.of("q", "How do I download music for offline?", "a", "Long-press a track and select Download. Downloaded tracks are available offline."),
                Map.of("q", "Can I use Saavan without internet?", "a", "Downloaded tracks play offline. Streaming requires internet connection.")
            )
        );
    }

    private String respond(String msg) {
        if (msg.isEmpty()) return "Hello! I'm the Saavan Virtual Assistant. How can I help you today?";

        if (matches(msg, "hi", "hello", "hey", "namaste", "hola", "good morning", "good evening"))
            return "Hello! Welcome to Saavan Music. I'm here to help you with music playback, playlists, settings, and more. What would you like to know?";

        if (matches(msg, "how are you", "kaise ho", "kya hal"))
            return "I'm doing great! Ready to help you with Saavan. Ask me anything about music, playlists, or settings.";

        if (matches(msg, "thank", "thanks", "dhanyavad", "shukriya"))
            return "You're welcome! Happy listening! 🎵";

        if (matches(msg, "bye", "goodbye", "exit", "quit"))
            return "Goodbye! Enjoy your music on Saavan. Come back anytime! 🎶";

        if (matches(msg, "play", "music", "song", "track", "listen"))
            return "To play music: open the app → browse tracks → tap any song. Tap the play button to start. Use next/previous to navigate. You can also search using the search bar.";

        if (matches(msg, "pause", "stop"))
            return "Tap the pause button (⏸) to pause. Tap play (▶) to resume. The player bar at the bottom shows the current track.";

        if (matches(msg, "next", "skip", "forward"))
            return "Tap the next button (⏭) to skip to the next track. Tap previous (⏮) to go back.";

        if (matches(msg, "volume", "sound", "loud"))
            return "Use your device's volume buttons to adjust. In-app volume control coming soon.";

        if (matches(msg, "repeat", "loop", "shuffle"))
            return "Repeat and shuffle controls are available in the player bar. Tap the repeat icon to cycle: off → repeat one → repeat all. Tap shuffle to randomize playback.";

        if (matches(msg, "playlist", "create playlist", "new playlist"))
            return "To create a playlist: Library → Create Playlist → enter a name. Add tracks by tapping the + button on any track. You can rename or delete playlists from Library.";

        if (matches(msg, "add to playlist", "add song"))
            return "Tap the + button next to any track, then select the playlist to add it to. You can also add from the track's context menu.";

        if (matches(msg, "delete playlist", "remove playlist"))
            return "Go to Library → tap the playlist → tap the menu (⋮) → Delete Playlist. This removes the playlist but not the tracks.";

        if (matches(msg, "favorite", "like", "heart", "liked"))
            return "Tap the heart (♥) icon next to any track to like it. Liked songs are saved in your Library under 'Favorites'. Tap again to unlike.";

        if (matches(msg, "library", "my music", "collection"))
            return "Library shows your playlists, liked songs, and recently played tracks. Access it from the bottom navigation or the Library button on the tracks screen.";

        if (matches(msg, "recent", "recently played", "history"))
            return "Recently played tracks appear in your Library. Saavan tracks your listening history to show recommendations.";

        if (matches(msg, "search", "find", "look for"))
            return "Use the search bar at the top of the tracks screen. Search by song title, artist name, or album. Results appear instantly.";

        if (matches(msg, "profile", "account", "my info", "personal"))
            return "View your profile from the Profile button. You can edit your name, view your phone number, and manage account settings.";

        if (matches(msg, "login", "sign in", "register", "otp", "phone"))
            return "Saavan uses phone number OTP login. Enter your phone number → receive OTP → verify. No passwords needed. No third-party login (Google/Facebook).";

        if (matches(msg, "logout", "sign out"))
            return "Go to Profile → Logout. This clears your session. You'll need to verify OTP again to log in.";

        if (matches(msg, "delete account", "remove account", "delete my data"))
            return "Go to Profile → Delete Account. This permanently removes your account, playlists, liked songs, and all data. This cannot be undone.";

        if (matches(msg, "change name", "edit profile", "update profile"))
            return "Go to Profile → Edit → change your name → Save. Your name is displayed in the app and on your profile.";

        if (matches(msg, "settings", "preferences", "config"))
            return "Access Settings from the Settings button on the tracks screen. You can change streaming quality, language, theme, and notification preferences.";

        if (matches(msg, "quality", "bitrate", "lossless", "high quality", "audio quality"))
            return "Go to Settings → Streaming Quality. Options: Lossless (best quality, more data), High (good balance), Normal (saves data).";

        if (matches(msg, "theme", "dark mode", "light mode", "appearance"))
            return "Saavan supports dark and light themes. Toggle from Settings → Appearance. The website also has a theme toggle in the top-right corner.";

        if (matches(msg, "language", "hindi", "english"))
            return "Language settings are in Settings → Language. Currently supports English. More languages coming soon.";

        if (matches(msg, "notification", "alerts"))
            return "Notification preferences are in Settings → Notifications. You can enable/disable push notifications for new music and updates.";

        if (matches(msg, "download", "offline", "save offline"))
            return "Long-press any track → Download. Downloaded tracks are stored locally and play without internet. Manage downloads in Library → Downloads.";

        if (matches(msg, "offline", "no internet", "without internet"))
            return "Downloaded tracks play offline. Streaming requires internet. Go to Library → Downloads to see your offline music.";

        if (matches(msg, "privacy", "data", "tracking", "analytics"))
            return "Saavan respects your privacy. Your data stays on your own server. No third-party tracking, analytics, or ads. Read the full Privacy Policy in the app or on the website.";

        if (matches(msg, "security", "safe", "secure"))
            return "Saavan uses JWT authentication, HTTPS, and server-side data storage. Your music files are served with signed URLs. No data leaves your server.";

        if (matches(msg, "open source", "github", "code", "license"))
            return "Saavan is open source under MIT license. Code is on GitHub: github.com/irahulsingh9/saavan-server and github.com/irahulsingh9/saavan-android.";

        if (matches(msg, "developer", "creator", "who made", "rahul"))
            return "Saavan is built by Rahul Singh. It's a self-hosted music platform with a Spring Boot server, Kotlin Android app, and web dashboard. MIT licensed.";

        if (matches(msg, "server", "backend", "api"))
            return "Saavan server is built with Spring Boot (Java). It runs on Render with PostgreSQL. APIs include auth, music, playlists, favorites, search, settings, and assistant.";

        if (matches(msg, "website", "landing", "dashboard", "admin"))
            return "The landing page is at saavan-server.onrender.com. The admin dashboard is at /admin. Both are served by the same Spring Boot server.";

        if (matches(msg, "not working", "error", "problem", "issue", "bug"))
            return "Sorry to hear that! Try: 1) Check your internet connection, 2) Restart the app, 3) Clear app data, 4) Re-login. If the issue persists, check the server status at /health.";

        if (matches(msg, "slow", "loading", "buffering"))
            return "Slow loading may be due to: 1) Slow internet, 2) Server waking up (free tier sleeps after 15 min idle), 3) Large music files. Try lowering streaming quality in Settings.";

        if (matches(msg, "crash", "closes", "stops"))
            return "If the app crashes: 1) Update to the latest version, 2) Clear app cache, 3) Reinstall the app. Report bugs on GitHub.";

        if (matches(msg, "can't login", "login fail", "otp not received"))
            return "If OTP is not received: 1) Check phone number format (+91XXXXXXXXXX), 2) Wait 30 seconds and retry, 3) Check SMS spam folder. OTP expires in 5 minutes.";

        if (matches(msg, "no sound", "no audio", "silent"))
            return "No sound? Check: 1) Device volume, 2) App volume, 3) Track file format (supported: MP3, FLAC, WAV, OGG), 4) Try a different track.";

        if (matches(msg, "file not found", "404", "not found"))
            return "File not found: The track may have been removed from the server. Check the server's media folder. Re-upload the track if needed.";

        if (matches(msg, "home", "main screen", "tracks"))
            return "The home screen shows all available tracks. Use the search bar to find specific songs. Tap a track to play. Use the buttons at the top for Profile, Library, and Settings.";

        if (matches(msg, "back", "return", "go back"))
            return "Tap the back button (←) in the top-left corner to go back. Or use your device's back button.";

        if (matches(msg, "help", "support", "faq"))
            return "I'm here to help! Ask me about music playback, playlists, favorites, settings, account, privacy, or troubleshooting. What do you need?";

                if (matches(msg, "what can you do", "capabilities", "features"))
            return "I can help with music playback, playlists, favorites, search, settings, account/profile, privacy, downloads, admin dashboard, website/server setup, and troubleshooting. Ask anything.";

        if (matches(msg, "admin", "dashboard", "analytics", "users", "kitne user"))
            return "Admin dashboard: open /admin on your Saavan server and unlock with SAAVAN_ADMIN_KEY. It shows users, login method, logins (24h/30d/365d), app opens (24h/30d/365d), playlists, and downloads. Privacy-safe only (no OTP/password/token/personal device data).";

        if (matches(msg, "download app", "apk", "install app", "android app"))
            return "The Android APK is not released yet. The Download buttons on the Saavan Music website are locked until 31 December 2026, 11:59 PM IST. After that time, use the Download button on the website, open the APK on Android, and allow install if asked.";

        if (matches(msg, "website not showing", "google", "seo", "rank", "search"))
            return "For Google visibility: deploy latest site, keep sitemap/robots/canonical/meta live, verify in Google Search Console, submit https://saavan-server.onrender.com/sitemap.xml, and request indexing. Ranking/indexing takes time (no instant #1 guarantee).";

        if (matches(msg, "render", "deploy", "live"))
            return "Render deploy: connect GitHub repo, deploy latest commit, and set env vars (DB/JWT/OTP/stream/admin and optional AI vars). If Render shows GitHub access error, reconnect Render GitHub app permissions for the repo.";

        return "I can help with Saavan Music app, website, server, admin dashboard, login/OTP, playlists, downloads, settings, privacy, and troubleshooting. Ask your question in simple words and I’ll guide you step by step.";
    }

    private boolean matches(String msg, String... keywords) {
        for (String kw : keywords) {
            if (msg.contains(kw)) return true;
        }
        return false;
    }
}
