package com.saavan.server.plain;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.saavan.server.plain.otp.OtpService;

import java.io.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

public class PlainServer {
    public static void main(String[] args) throws Exception {
        OtpService otp = new OtpService();
        int port = 8082;
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);

        server.createContext("/health", ex -> respond(ex, 200, "saavan-plain-ok"));

        server.createContext("/auth/otp/request", ex -> {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) { respond(ex, 405, "method not allowed"); return; }
            String body = readBody(ex);
            String phone = extract(body, "phone");
            try {
                String res = otp.requestOtp(phone);
                respond(ex, 200, res);
            } catch (Exception e) {
                respond(ex, 400, "{\"error\":\"" + e.getMessage() + "\"}");
            }
        });

        server.createContext("/auth/otp/verify", ex -> {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) { respond(ex, 405, "method not allowed"); return; }
            String body = readBody(ex);
            String phone = extract(body, "phone");
            String code = extract(body, "otp");
            try {
                String res = otp.verifyOtp(phone, code);
                respond(ex, 200, res);
            } catch (Exception e) {
                respond(ex, 400, "{\"error\":\"" + e.getMessage() + "\"}");
            }
        });

        server.setExecutor(null);
        server.start();
        System.out.println("Saavan plain server started on port " + port);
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
