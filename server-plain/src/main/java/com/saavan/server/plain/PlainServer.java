package com.saavan.server.plain;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;

public class PlainServer {
    public static void main(String[] args) throws IOException {
        int port = 8082;
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/health", exchange -> {
            String body = "saavan-plain-ok";
            exchange.sendResponseHeaders(200, body.length());
            try (OutputStream os = exchange.getResponseBody()) { os.write(body.getBytes()); }
        });
        server.setExecutor(null);
        server.start();
        System.out.println("Saavan plain server started on port " + port);
    }
}
