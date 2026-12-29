package com.saavan.server.spring.ai;

import java.util.regex.Pattern;

public final class SaavanRuleResponder {
    private SaavanRuleResponder() {
    }

    public static String respond(String message) {
        String msg = message == null ? "" : message.toLowerCase().trim();
        if (msg.isEmpty()) return "Hello! I'm Saavan AI. How can I help you today?";

        if (matches(msg, "jiosaavan", "jio saavan", "jiosaavn", "jio saavn", "kya ye saavan", "kya yeh saavan", "is this saavan"))
            return "Yeh Saavan hai — Rahul Singh dwara banaya gaya ek free, open-source, self-hosted music platform. Saavan aapke apne server par chalta hai, jisme ads, tracking aur third-party accounts nahi hain.";

        if (matches(msg, "what is saavan", "saavan kya hai", "saavan kya h", "about saavan", "saavan ke bare", "saavan ke baare", "saavan kya"))
            return "Saavan Music is a free, open-source, self-hosted music server and Android app. You run it on your own server and stream your own music collection. It has no ads, no tracking and no third-party accounts.";

        if (matches(msg, "hi", "hello", "hey", "namaste", "namaskar", "hola", "good morning", "good evening"))
            return "Hello! Welcome to Saavan Music. I'm Saavan AI. I can help you with music playback, playlists, settings, account and more. What would you like to know?";

        if (matches(msg, "how are you", "kaise ho", "kya hal", "kya haal", "kaisa hai"))
            return "I'm doing great! Ready to help you with Saavan. Ask me anything about music, playlists, or settings.";

        if (matches(msg, "thank", "thanks", "dhanyavad", "dhanyawad", "shukriya"))
            return "You're welcome! Happy listening! 🎵";

        if (matches(msg, "bye", "goodbye", "exit", "quit", "alvida"))
            return "Goodbye! Enjoy your music on Saavan. Come back anytime! 🎶";

        if (matches(msg, "download app", "apk", "install app", "android app", "app download", "app kaise download"))
            return "The Android APK is not released yet. The Download buttons on the Saavan Music website are locked until 31 December 2026, 11:59 PM IST. After that time, use the Download button on the website, open the APK on Android, and allow install if asked.";

        if (matches(msg, "preregister", "pre register", "pre-register", "early access"))
            return "You can pre-register on the Saavan website with the Pre-register button. Enter your name and 10-digit mobile number. You will get a pre-registration number and we will contact you when Saavan opens.";

        if (matches(msg, "delete playlist", "remove playlist", "playlist delete", "playlist hatana"))
            return "Go to Library → tap the playlist → tap the menu (⋮) → Delete Playlist. This removes the playlist but not the tracks.";

        if (matches(msg, "create playlist", "create a playlist", "make playlist", "make a playlist", "new playlist", "playlist create", "playlist kaise", "playlist banao", "playlist banana", "playlist bana"))
            return "To create a playlist: Library → Create Playlist → enter a name. Add tracks by tapping the + button on any track. You can rename or delete playlists from Library.";

        if (matches(msg, "add to playlist", "add song", "playlist me add", "playlist mein add"))
            return "Tap the + button next to any track, then select the playlist to add it to. You can also add from the track's context menu.";

        if (matches(msg, "playlist"))
            return "Playlists are in your Library. You can create, rename and delete playlists from the Library screen, and add tracks with the + button.";

        if (matches(msg, "delete account", "remove account", "delete my data", "account delete", "account hatana"))
            return "Go to Profile → Delete Account. This permanently removes your account, playlists, liked songs, and all data. This cannot be undone.";

        if (matches(msg, "account"))
            return "Your account uses phone number OTP login. Open Profile to see your details, edit your name, log out, or delete your account.";

        if (matches(msg, "quit")) {
            return "Goodbye! Enjoy your music on Saavan. Come back anytime! 🎶";
        }

        if (matches(msg, "play", "music", "song", "track", "listen", "gaana", "gana", "geet", "sangeet", "baja", "bajao", "sunna", "suno"))
            return "To play music: open the app → browse tracks → tap any song. Tap the play button to start. Use next/previous to navigate. You can also search using the search bar.";

        if (matches(msg, "pause", "stop", "band", "roko", "pause karo"))
            return "Tap the pause button (⏸) to pause. Tap play (▶) to resume. The player bar at the bottom shows the current track.";

        if (matches(msg, "next", "skip", "forward", "agla", "agla gaana"))
            return "Tap the next button (⏭) to skip to the next track. Tap previous (⏮) to go back.";

        if (matches(msg, "volume", "sound", "loud", "awaaz", "aawaz"))
            return "Use your device's volume buttons to adjust. In-app volume control coming soon.";

        if (matches(msg, "repeat", "loop", "shuffle"))
            return "Repeat and shuffle controls are available in the player bar. Tap the repeat icon to cycle: off → repeat one → repeat all. Tap shuffle to randomize playback.";

        if (matches(msg, "favorite", "favourite", "like", "heart", "liked", "pasand"))
            return "Tap the heart (♥) icon next to any track to like it. Liked songs are saved in your Library under 'Favorites'. Tap again to unlike.";

        if (matches(msg, "library", "my music", "collection", "mera music"))
            return "Library shows your playlists, liked songs, and recently played tracks. Access it from the bottom navigation or the Library button on the tracks screen.";

        if (matches(msg, "recent", "recently played", "history"))
            return "Recently played tracks appear in your Library. Saavan tracks your listening history to show recommendations.";

        if (matches(msg, "search", "find", "look for", "dhundo", "khoj"))
            return "Use the search bar at the top of the tracks screen. Search by song title, artist name, or album. Results appear instantly.";

        if (matches(msg, "change name", "edit profile", "update profile", "naam badlo", "naam change"))
            return "Go to Profile → Edit → change your name → Save. Your name is displayed in the app and on your profile.";

        if (matches(msg, "profile", "my info", "personal"))
            return "View your profile from the Profile button. You can edit your name, view your phone number, and manage account settings.";

        if (matches(msg, "can't login", "cannot login", "login fail", "otp not received", "otp nahi", "otp aa nahi"))
            return "If OTP is not received: 1) Check phone number format (+91XXXXXXXXXX), 2) Wait 30 seconds and retry, 3) Check SMS spam folder. OTP expires in 5 minutes.";

        if (matches(msg, "login", "sign in", "register", "otp", "phone", "signed in"))
            return "Saavan uses phone number OTP login. Enter your phone number → receive OTP → verify. No passwords needed. No third-party login (Google/Facebook).";

        if (matches(msg, "logout", "sign out", "log out"))
            return "Go to Profile → Logout. This clears your session. You'll need to verify OTP again to log in.";

        if (matches(msg, "quality", "bitrate", "lossless", "high quality", "audio quality", "sound quality"))
            return "Go to Settings → Streaming Quality. Options: Lossless (best quality, more data), High (good balance), Normal (saves data).";

        if (matches(msg, "theme", "dark mode", "light mode", "appearance"))
            return "Saavan supports dark and light themes. Toggle from Settings → Appearance. The website also has a theme toggle in the top-right corner.";

        if (matches(msg, "language setting", "language settings", "change language", "language change", "language kaise", "app language", "bhasha", "language support", "supported language", "supported languages"))
            return "Language settings are in Settings → Language. Currently supports English. More languages coming soon.";

        if (matches(msg, "notification", "notifications", "alerts"))
            return "Notification preferences are in Settings → Notifications. You can enable/disable push notifications for new music and updates.";

        if (matches(msg, "settings", "preferences", "config", "setting"))
            return "Access Settings from the Settings button on the tracks screen. You can change streaming quality, language, theme, and notification preferences.";

        if (matches(msg, "offline", "no internet", "without internet", "bina internet"))
            return "Downloaded tracks play offline. Streaming requires internet. Go to Library → Downloads to see your offline music.";

        if (matches(msg, "download", "save offline"))
            return "Long-press any track → Download. Downloaded tracks are stored locally and play without internet. Manage downloads in Library → Downloads.";

        if (matches(msg, "privacy", "tracking", "analytics", "data safe"))
            return "Saavan respects your privacy. Your data stays on your own server. No third-party tracking, analytics, or ads. Read the full Privacy Policy in the app or on the website.";

        if (matches(msg, "security", "safe", "secure"))
            return "Saavan uses JWT authentication, HTTPS, and server-side data storage. Your music files are served with signed URLs. No data leaves your server.";

        if (matches(msg, "open source", "github", "license", "code"))
            return "Saavan is open source under MIT license. Code is on GitHub: github.com/irahulsingh9/saavan-server and github.com/irahulsingh9/saavan-android.";

        if (matches(msg, "developer", "creator", "who made", "rahul", "kisne banaya"))
            return "Saavan is built by Rahul Singh. It's a self-hosted music platform with a Spring Boot server, Kotlin Android app, and web dashboard. MIT licensed.";

        if (matches(msg, "not working", "error", "problem", "issue", "bug", "kaam nahi", "dikkat", "samajh nahi"))
            return "Sorry to hear that! Try: 1) Check your internet connection, 2) Restart the app, 3) Clear app data, 4) Re-login. If the issue persists, check the server status at /health.";

        if (matches(msg, "slow", "loading", "buffering"))
            return "Slow loading may be due to: 1) Slow internet, 2) Server waking up (free tier sleeps after 15 min idle), 3) Large music files. Try lowering streaming quality in Settings.";

        if (matches(msg, "crash", "closes", "stops"))
            return "If the app crashes: 1) Update to the latest version, 2) Clear app cache, 3) Reinstall the app. Report bugs on GitHub.";

        if (matches(msg, "no sound", "no audio", "silent"))
            return "No sound? Check: 1) Device volume, 2) App volume, 3) Track file format (supported: MP3, FLAC, WAV, OGG), 4) Try a different track.";

        if (matches(msg, "file not found", "404", "not found"))
            return "File not found: The track may have been removed from the server. Check the server's media folder. Re-upload the track if needed.";

        if (matches(msg, "back", "return", "go back", "piche", "peeche"))
            return "Tap the back button (←) in the top-left corner to go back. Or use your device's back button.";

        if (matches(msg, "home", "main screen", "tracks"))
            return "The home screen shows all available tracks. Use the search bar to find specific songs. Tap a track to play. Use the buttons at the top for Profile, Library, and Settings.";

        if (matches(msg, "what can you do", "capabilities", "features", "kya kar sakte"))
            return "I can help with music playback, playlists, favorites, search, settings, account/profile, privacy, downloads, admin dashboard, website/server setup, and troubleshooting. Ask anything.";

        if (matches(msg, "admin", "dashboard", "analytics", "kitne user"))
            return "Admin dashboard: open /admin on your Saavan server and unlock with SAAVAN_ADMIN_KEY. It shows users, login method, logins (24h/30d/365d), app opens (24h/30d/365d), playlists, and downloads. Privacy-safe only (no OTP/password/token/personal device data).";

        if (matches(msg, "server", "backend", "api"))
            return "Saavan server is built with Spring Boot (Java). It runs on Render with PostgreSQL. APIs include auth, music, playlists, favorites, search, settings, and assistant.";

        if (matches(msg, "website", "landing", "saavan-server"))
            return "The landing page is at saavan-server.onrender.com. The admin dashboard is at /admin. Both are served by the same Spring Boot server.";

        if (matches(msg, "help", "support", "faq", "madad", "sahayata"))
            return "I'm here to help! Ask me about music playback, playlists, favorites, settings, account, privacy, or troubleshooting. What do you need?";

        if (matches(msg, "render", "deploy", "live"))
            return "Render deploy: connect GitHub repo, deploy latest commit, and set env vars (DB/JWT/OTP/stream/admin and optional AI vars). If Render shows GitHub access error, reconnect Render GitHub app permissions for the repo.";

        return "I can help with Saavan Music app, website, server, admin dashboard, login/OTP, playlists, downloads, settings, privacy, and troubleshooting. Ask your question in simple words and I’ll guide you step by step.";
    }

    private static boolean matches(String msg, String... keywords) {
        for (String kw : keywords) {
            if (kw == null) continue;
            String k = kw.toLowerCase().trim();
            if (k.isEmpty()) continue;
            // Whole-word match so "hi" does not match "this" or "photosynthesis".
            Pattern p = Pattern.compile("(?<![a-z0-9])" + Pattern.quote(k) + "(?![a-z0-9])");
            if (p.matcher(msg).find()) return true;
        }
        return false;
    }
}
