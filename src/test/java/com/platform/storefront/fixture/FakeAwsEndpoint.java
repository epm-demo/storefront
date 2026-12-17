package com.platform.storefront.fixture;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public final class FakeAwsEndpoint implements AutoCloseable {

    private static final int OK = 200;
    private static final String EMPTY_JSON = "{}";

    private final HttpServer server;
    private final List<Headers> receivedHeaders = new CopyOnWriteArrayList<>();
    private volatile int status = OK;
    private volatile String body = EMPTY_JSON;

    public FakeAwsEndpoint() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::answer);
        server.start();
    }

    public URI uri() {
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    }

    public void answerWith(int status, String body) {
        this.status = status;
        this.body = body;
    }

    public List<Headers> receivedHeaders() {
        return List.copyOf(receivedHeaders);
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private void answer(HttpExchange exchange) throws IOException {
        try (exchange) {
            exchange.getRequestBody().readAllBytes();
            receivedHeaders.add(exchange.getRequestHeaders());
            var bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/x-amz-json-1.0");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }
}
