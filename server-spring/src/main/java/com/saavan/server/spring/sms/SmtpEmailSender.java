package com.saavan.server.spring.sms;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

public class SmtpEmailSender {
    private final String host;
    private final int port;
    private final String user;
    private final String pass;
    private final int connectTimeoutMs;
    private final int readTimeoutMs;

    public SmtpEmailSender(String host, int port, String user, String pass) {
        this(host, port, user, pass, 10000, 15000);
    }

    public SmtpEmailSender(String host, int port, String user, String pass, int connectTimeoutMs, int readTimeoutMs) {
        this.host = host;
        this.port = port;
        this.user = user;
        this.pass = pass;
        this.connectTimeoutMs = connectTimeoutMs;
        this.readTimeoutMs = readTimeoutMs;
    }

    public boolean send(String to, String subject, String body) {
        Socket socket = null;
        try {
            socket = new Socket();
            socket.connect(new java.net.InetSocketAddress(host, port), connectTimeoutMs);
            socket.setSoTimeout(readTimeoutMs);
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            BufferedWriter out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            String line;
            // greeting
            line = readLine(in);
            if (!line.startsWith("220")) return fail("greeting", line);
            write(out, "EHLO saavan");
            // read multi-line EHLO
            while ((line = readLine(in)) != null && !line.matches("^\\d{3} .*")) { /* consume */ }
            if (line == null || !line.startsWith("250")) return fail("ehlo", line);
            // STARTTLS
            write(out, "STARTTLS");
            line = readLine(in);
            if (!line.startsWith("220")) return fail("starttls", line);
            javax.net.ssl.SSLSocketFactory sslFactory = (javax.net.ssl.SSLSocketFactory) javax.net.ssl.SSLSocketFactory.getDefault();
            SSLSocket ssl = (SSLSocket) sslFactory.createSocket(socket, host, port, true);
            ssl.startHandshake();
            in = new BufferedReader(new InputStreamReader(ssl.getInputStream(), StandardCharsets.UTF_8));
            out = new BufferedWriter(new OutputStreamWriter(ssl.getOutputStream(), StandardCharsets.UTF_8));
            write(out, "EHLO saavan");
            while ((line = readLine(in)) != null && !line.matches("^\\d{3} .*")) { /* consume */ }
            if (line == null || !line.startsWith("250")) return fail("ehlo2", line);
            // AUTH LOGIN
            write(out, "AUTH LOGIN");
            line = readLine(in);
            if (!line.startsWith("334")) return fail("auth", line);
            write(out, Base64.getEncoder().encodeToString(user.getBytes(StandardCharsets.UTF_8)));
            line = readLine(in);
            if (!line.startsWith("334")) return fail("auth-user", line);
            write(out, Base64.getEncoder().encodeToString(pass.getBytes(StandardCharsets.UTF_8)));
            line = readLine(in);
            if (!line.startsWith("235")) return fail("auth-pass", line);
            // MAIL FROM
            write(out, "MAIL FROM:<" + user + ">");
            line = readLine(in);
            if (!line.startsWith("250")) return fail("mailfrom", line);
            // RCPT TO
            write(out, "RCPT TO:<" + to + ">");
            line = readLine(in);
            if (!line.startsWith("250")) return fail("rcpt", line);
            // DATA
            write(out, "DATA");
            line = readLine(in);
            if (!line.startsWith("354")) return fail("data", line);
            out.write("From: " + user + "\r\n");
            out.write("To: " + to + "\r\n");
            out.write("Subject: " + subject + "\r\n");
            out.write("Content-Type: text/plain; charset=UTF-8\r\n");
            out.write("\r\n");
            out.write(body + "\r\n");
            out.write(".\r\n");
            out.flush();
            line = readLine(in);
            if (!line.startsWith("250")) return fail("send", line);
            write(out, "QUIT");
            return true;
        } catch (Exception e) {
            System.err.println("SMTP send failed to " + to + ": " + e.getMessage());
            return false;
        } finally {
            try { if (socket != null) socket.close(); } catch (Exception ignored) {}
        }
    }

    private void write(BufferedWriter out, String cmd) throws IOException {
        out.write(cmd + "\r\n");
        out.flush();
    }

    private String readLine(BufferedReader in) throws IOException {
        return in.readLine();
    }

    private boolean fail(String step, String line) {
        System.err.println("SMTP " + step + " failed: " + (line == null ? "null" : line));
        return false;
    }
}
