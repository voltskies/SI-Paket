package controller;

import com.sun.net.httpserver.HttpServer;
import controller.auth.AuthController;
import controller.paket.PaketController;
import controller.gudang.GudangController;
import controller.kurir.KurirController;
import controller.tracking.TrackingController;
import controller.docs.DocsController;
import filter.AuthFilter;
import util.HttpUtil;
import util.JsonUtil;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.logging.Level;
import java.util.logging.Logger;

public class AppServer {
    private static final Logger LOGGER = Logger.getLogger(AppServer.class.getName());
    private static HttpServer server;

    public static void main(String[] args) throws IOException {
        int port = resolvePort();

        try {
            server = HttpServer.create(new InetSocketAddress(port), 0);
        } catch (IOException e) {
            LOGGER.log(Level.SEVERE, "Gagal memulai server pada port " + port + ": " + e.getMessage());
            throw e;
        }
        server.setExecutor(null); // default executor

        // Register routes - each controller handles its own routing internally
        registerRoutes();

        // Default 404 handler
        server.createContext("/", exchange -> handleDefault(exchange));

        server.start();
        LOGGER.info("HTTP Server started on port " + port);
    }

    private static int resolvePort() {
        String portEnv = System.getenv().getOrDefault("PORT", "8080");
        try {
            return Integer.parseInt(portEnv.trim());
        } catch (NumberFormatException e) {
            throw new IllegalStateException("Environment variable PORT tidak valid (harus angka): '" + portEnv + "'", e);
        }
    }

    private static void registerRoutes() {
        // Auth - single handler for all /api/auth/* and /api/users/profile
        AuthController authController = new AuthController();
        server.createContext("/api/auth/register", authController);
        server.createContext("/api/auth/login", authController);
        server.createContext("/api/auth/logout", authController);
        server.createContext("/api/users/profile", authController);

        // Paket
        PaketController paketController = new PaketController();
        server.createContext("/api/paket/cek-ongkir", paketController);
        server.createContext("/api/paket", paketController); // POST & GET
        server.createContext("/api/paket/saya", paketController);
        server.createContext("/api/paket/", paketController); // GET /api/paket/{no_resi}

        // Gudang
        GudangController gudangController = new GudangController();
        server.createContext("/api/gudang/paket", gudangController);
        server.createContext("/api/gudang/paket/", gudangController);

        // Kurir
        KurirController kurirController = new KurirController();
        server.createContext("/api/kurir", kurirController);
        server.createContext("/api/kurir/tugas", kurirController);
        server.createContext("/api/kurir/paket/", kurirController);
        server.createContext("/api/kurir/ketersediaan", kurirController);

        // Tracking
        TrackingController trackingController = new TrackingController();
        server.createContext("/api/tracking/", trackingController);

        // Docs (Swagger UI & OpenAPI spec)
        DocsController docsController = new DocsController();
        server.createContext("/docs", docsController);
        server.createContext("/docs/", docsController);
        server.createContext("/api-docs", docsController);
        server.createContext("/api-docs.json", docsController);
    }

    private static void handleDefault(com.sun.net.httpserver.HttpExchange exchange) {
        String method = exchange.getRequestMethod();
        if ("OPTIONS".equalsIgnoreCase(method)) {
            try {
                HttpUtil.setCorsHeaders(exchange);
                exchange.sendResponseHeaders(204, -1);
            } catch (IOException e) {
                LOGGER.log(Level.WARNING, "Error handling OPTIONS: " + e.getMessage());
            }
            return;
        }

        try {
            HttpUtil.sendResponse(exchange, 404, new dto.ErrorResponse("Endpoint tidak ditemukan", 404));
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Error sending 404: " + e.getMessage());
        }
    }

    public static void setCorsHeaders(com.sun.net.httpserver.HttpExchange exchange) {
        HttpUtil.setCorsHeaders(exchange);
    }

    public static void shutdown() {
        if (server != null) {
            server.stop(0);
            LOGGER.info("HTTP Server stopped");
        }
    }
}