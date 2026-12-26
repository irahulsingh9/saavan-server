package com.saavan.server.plain;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import com.saavan.server.plain.otp.OtpService;

import java.io.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

public class PlainServer {
    private static final Pattern PHONE = Pattern.compile("^\\+?[0-9]{7,15}$");
    private static final Pattern OTP = Pattern.compile("^[0-9]{4,8}$");
    private static final RateLimiter REQUEST_LIMITER = new RateLimiter(5, 10 * 60 * 1000L);
    private static final RateLimiter VERIFY_LIMITER = new RateLimiter(10, 10 * 60 * 1000L);

    public static void main(String[] args) throws Exception {
        OtpService otp = new OtpService();
        int port = 8082;
        // Reference/dev module: loopback only. Production backend is server-spring behind the reverse proxy.
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.setExecutor(Executors.newFixedThreadPool(16));

        server.createContext("/health", ex -> respond(ex, 200, "saavan-plain-ok"));

        server.createContext("/ready", ex -> {
            try {
                Class.forName("org.postgresql.Driver");
                try (Connection c = DriverManager.getConnection(
                        "jdbc:postgresql://127.0.0.1:5432/saavan", "postgres", "saavanpass")) {
                    respond(ex, 200, "{\"status\":\"ready\"}");
                }
            } catch (Exception e) {
                respond(ex, 503, "{\"status\":\"not ready\"}");
            }
        });

        server.createContext("/auth/otp/request", guarded(ex -> {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) { respond(ex, 405, "{\"error\":\"method not allowed\"}"); return; }
            String body = readBody(ex);
            String phone = extract(body, "phone");
            if (phone == null || !PHONE.matcher(phone).matches()) { respond(ex, 400, "{\"error\":\"invalid phone\"}"); return; }
            if (!REQUEST_LIMITER.allow(phone)) { respond(ex, 429, "{\"error\":\"too many requests, try later\"}"); return; }
            String res;
            try { res = otp.requestOtp(phone); }
            catch (IllegalArgumentException e) { respond(ex, 400, error(e)); return; }
            catch (IllegalStateException e) { respond(ex, 409, error(e)); return; }
            catch (Exception e) { respond(ex, 500, "{\"error\":\"internal server error\"}"); return; }
            respond(ex, 200, res);
        }));

        server.createContext("/auth/otp/verify", guarded(ex -> {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) { respond(ex, 405, "{\"error\":\"method not allowed\"}"); return; }
            String body = readBody(ex);
            String phone = extract(body, "phone");
            String code = extract(body, "otp");
            if (phone == null || !PHONE.matcher(phone).matches()) { respond(ex, 400, "{\"error\":\"invalid phone\"}"); return; }
            if (code == null || !OTP.matcher(code).matches()) { respond(ex, 400, "{\"error\":\"invalid otp\"}"); return; }
            if (!VERIFY_LIMITER.allow(phone)) { respond(ex, 429, "{\"error\":\"too many attempts, try later\"}"); return; }
            String res;
            try { res = otp.verifyOtp(phone, code); }
            catch (IllegalArgumentException e) { respond(ex, 400, error(e)); return; }
            catch (IllegalStateException e) { respond(ex, 409, error(e)); return; }
            catch (Exception e) { respond(ex, 500, "{\"error\":\"internal server error\"}"); return; }
            respond(ex, 200, res);
        }));

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.stop(2);
            System.out.println("Saavan plain server stopped");
        }));

        server.start();
        System.out.println("Saavan plain server started on port " + port);
    }

    private static HttpHandler guarded(HttpHandler h) {
        return ex -> {
            try {
                h.handle(ex);
            } catch (Throwable t) {
                try { respond(ex, 500, "{\"error\":\"internal server error\"}"); } catch (Exception ignored) { }
            }
        };
    }

    private static String error(Exception e) {
        String m = e.getMessage() == null ? "error" : e.getMessage();
        return "{\"error\":\"" + m.replace("\\", "\\\\").replace("\"", "\\\"") + "\"}";
    }

    private static String readBody(HttpExchange ex) throws IOException {
        InputStream is = ex.getRequestBody();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[1024];
        int n;
        while ((n = is.read(buf)) != -1) baos.write(buf, 0, n);
        return baos.toString(StandardCharsets.UTF_8);
    }

    private static void respond(HttpExchange ex, int code, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json");
        ex.sendResponseHeaders(code, b.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(b); }
    }

    private static String extract(String json, String key) {
        if (json == null) return null;
        String search = "\"" + key + "\"";
        int i = json.indexOf(search);
        if (i < 0) return null;
        int colon = json.indexOf(':', i);
        int q1 = json.indexOf('"', colon);
        int q2 = json.indexOf('"', q1 + 1);
        if (q1 < 0 || q2 < 0) return null;
        return json.substring(q1 + 1, q2);
    }
}
