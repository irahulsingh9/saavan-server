package com.saavan.server.spring.admin;

import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api/assistant")
public class AssistantController {

    private static final List<Map<String, String>> FAQS = List.of(
        Map.of("q", "How do I download music in 24-Bit Lossless?",
               "a", "Open Settings → Streaming quality and select Lossless."),
        Map.of("q", "How do I switch between Individual and Family plans?",
               "a", "Tap Current subscription on your Profile to change plans anytime."),
        Map.of("q", "How do I reset my password?",
               "a", "Go to Profile → Personal Info → Password and tap the edit icon."),
        Map.of("q", "How do I create a playlist?",
               "a", "Go to Library → Playlists → + New playlist and name it."),
        Map.of("q", "How do I delete my account?",
               "a", "Go to Profile → Delete account and follow the steps.")
    );

    private static final List<String> TOPICS = List.of(
        "Account", "Payments", "Subscription", "Promo code", "Refund", "Plans", "Talk to Agent", "Other"
    );

    @GetMapping("/topics")
    public Map<String, Object> topics() {
        return Map.of("topics", TOPICS, "faqs", FAQS);
    }

    @PostMapping("/chat")
    public Map<String, Object> chat(@RequestBody Map<String, String> body) {
        String message = body == null ? "" : body.getOrDefault("message", "").toLowerCase().trim();
        String reply = respond(message);
        return Map.of("reply", reply, "timestamp", System.currentTimeMillis());
    }

    private String respond(String msg) {
        if (msg.isBlank()) {
            return "Hi! I'm Saavan's virtual assistant. Pick a topic below or send a message and I'll help right away.";
        }
        if (msg.contains("download") || msg.contains("lossless") || msg.contains("quality")) {
            return "To download music in 24-Bit Lossless, open Settings → Streaming quality and select Lossless. You can also download tracks for offline listening from the track menu.";
        }
        if (msg.contains("playlist")) {
            return "To create a playlist, go to Library → Playlists → tap '+ New playlist' and give it a name. You can add songs by tapping the three-dot menu on any track.";
        }
        if (msg.contains("password") || msg.contains("reset")) {
            return "To reset your password, go to Profile → Personal Info → Password and tap the edit icon. You'll need to verify with OTP.";
        }
        if (msg.contains("plan") || msg.contains("subscription") || msg.contains("family") || msg.contains("individual")) {
            return "To switch plans, tap 'Current subscription' on your Profile page. You can change between Individual and Family plans anytime.";
        }
        if (msg.contains("delete") || msg.contains("account")) {
            return "To delete your account, go to Profile → Delete account. Please note this permanently removes your playlists, liked songs, offline downloads, and subscription.";
        }
        if (msg.contains("refund")) {
            return "For refund requests, please contact our support team with your transaction details. Refunds are processed within 5-7 business days.";
        }
        if (msg.contains("promo") || msg.contains("code") || msg.contains("coupon")) {
            return "To redeem a promo code, go to Profile → Subscription → Redeem code and enter your code.";
        }
        if (msg.contains("login") || msg.contains("otp") || msg.contains("phone")) {
            return "To log in, enter your phone number on the login screen. You'll receive a 6-digit OTP. Enter it to access your account.";
        }
        if (msg.contains("hello") || msg.contains("hi") || msg.contains("hey")) {
            return "Hello! I'm Saavan's virtual assistant. How can I help you today? You can ask about downloads, playlists, subscriptions, or any other topic.";
        }
        if (msg.contains("help") || msg.contains("support")) {
            return "I'm here to help! You can ask me about: downloads, playlists, subscriptions, account settings, or any other Saavan feature. What would you like to know?";
        }
        return "I'm not sure about that. Try asking about downloads, playlists, subscriptions, account settings, or tap one of the topic buttons below. You can also tap 'Talk to Agent' to speak with a human.";
    }
}
