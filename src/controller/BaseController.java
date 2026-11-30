package controller;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import exception.ApiException;
import util.HttpUtil;

import java.io.IOException;
import java.util.logging.Logger;

public abstract class BaseController implements HttpHandler {
    protected static final Logger LOGGER = Logger.getLogger(BaseController.class.getName());

    @Override
    public final void handle(HttpExchange exchange) throws IOException {
        String correlationId = "REQ-" + java.util.UUID.randomUUID().toString().substring(0, 8);
        LOGGER.info(() -> "[" + correlationId + "] " + exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath());
        
        try {
            handleInternal(exchange);
        } catch (ApiException e) {
            HttpUtil.sendError(exchange, e);
        } catch (Exception e) {
            HttpUtil.sendError(exchange, e);
        }
    }

    protected abstract void handleInternal(HttpExchange exchange) throws IOException;

    protected void sendResponse(HttpExchange exchange, int statusCode, Object response) throws IOException {
        HttpUtil.sendResponse(exchange, statusCode, response);
    }

    protected void sendCors(HttpExchange exchange) {
        HttpUtil.setCorsHeaders(exchange);
    }

    protected void handleOptions(HttpExchange exchange) throws IOException {
        HttpUtil.setCorsHeaders(exchange);
        exchange.sendResponseHeaders(204, -1);
    }
}