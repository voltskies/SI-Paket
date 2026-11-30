package util;

import exception.ApiException;
import exception.DatabaseException;
import exception.InternalException;
import exception.ValidationException;
import util.JsonUtil;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.UUID;

import com.sun.net.httpserver.HttpExchange;

public class HttpUtil {
    private static final Logger LOGGER = Logger.getLogger(HttpUtil.class.getName());

    private HttpUtil() {}

    public static void sendResponse(HttpExchange exchange, int statusCode, Object response) throws IOException {
        String json = JsonUtil.toJson(response);
        setCorsHeaders(exchange);
        exchange.getResponseHeaders().add("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(statusCode, json.getBytes(StandardCharsets.UTF_8).length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(json.getBytes(StandardCharsets.UTF_8));
        }
    }

    public static void sendError(HttpExchange exchange, Throwable throwable) throws IOException {
        if (exchange.getResponseCode() != -1) {
            LOGGER.log(Level.WARNING, "Response sudah terkirim, error tidak dapat dibalas: {0}", throwable.getMessage());
            return;
        }
        String correlationId = UUID.randomUUID().toString().substring(0, 8);
        
        if (throwable instanceof ApiException apiEx) {
            int status = apiEx.getStatusCode();
            String message = apiEx.getMessage();
            
            if (throwable instanceof ValidationException) {
                LOGGER.log(Level.WARNING, "[{0}] Validation error: {1}", new Object[]{correlationId, message});
            } else if (throwable instanceof DatabaseException) {
                LOGGER.log(Level.SEVERE, "[{0}] Database error: {1}", new Object[]{correlationId, throwable.getMessage()});
                if (throwable.getCause() != null) {
                    LOGGER.log(Level.SEVERE, "[{0}] Cause: {1}", new Object[]{correlationId, throwable.getCause().getMessage()});
                }
                // Don't expose internal DB details
                message = "Terjadi kesalahan server internal";
            } else {
                LOGGER.log(Level.WARNING, "[{0}] API error ({1}): {2}", new Object[]{correlationId, status, message});
            }
            
            dto.ErrorResponse errorResponse = new dto.ErrorResponse(message, status);
            sendResponse(exchange, status, errorResponse);
        } else {
            LOGGER.log(Level.SEVERE, "[{0}] Unexpected error: {1}", new Object[]{correlationId, throwable.getMessage()});
            throwable.printStackTrace();
            
            dto.ErrorResponse errorResponse = new dto.ErrorResponse("Internal server error", 500);
            sendResponse(exchange, 500, errorResponse);
        }
    }

    public static void setCorsHeaders(HttpExchange exchange) {
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        String allowedOrigin;
        
        if (origin != null && (origin.startsWith("http://localhost:") || origin.startsWith("http://127.0.0.1:"))) {
            allowedOrigin = origin;
        } else {
            allowedOrigin = origin != null ? origin : "*";
        }
        
        exchange.getResponseHeaders().add("Access-Control-Allow-Origin", allowedOrigin);
        exchange.getResponseHeaders().add("Access-Control-Allow-Methods", "GET, POST, PUT, PATCH, DELETE, OPTIONS");
        exchange.getResponseHeaders().add("Access-Control-Allow-Headers", "Content-Type, Authorization");
        
        if (!"*".equals(allowedOrigin)) {
            exchange.getResponseHeaders().add("Access-Control-Allow-Credentials", "true");
        }
    }

    public static <T> T readAndParseBody(HttpExchange exchange, Class<T> clazz) throws IOException {
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        return JsonUtil.fromJson(body, clazz);
    }

    public static String getCorrelationId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}