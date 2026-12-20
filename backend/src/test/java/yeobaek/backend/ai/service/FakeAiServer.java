package yeobaek.backend.ai.service;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

// 제공자 클라이언트 테스트가 HTTP 응답 형태만 바꿔 가며 확인할 수 있게 하는 가짜 서버다.
final class FakeAiServer implements AutoCloseable {

    private final HttpServer server;
    private volatile int status = 200;
    private volatile String body = "{}";
    private volatile Map<String, String> headers = Map.of();
    private volatile String lastBody;
    private volatile String lastPath;
    private volatile Map<String, String> receivedHeaders = Map.of();

    FakeAiServer() {
        try {
            server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        server.createContext("/", this::respond);
        server.start();
    }

    String baseUrl() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    void respondWith(int status, String body) {
        respondWith(status, body, Map.of());
    }

    void respondWith(int status, String body, Map<String, String> headers) {
        this.status = status;
        this.body = body;
        this.headers = headers;
    }

    String receivedBody() {
        return lastBody;
    }

    String receivedPath() {
        return lastPath;
    }

    String receivedHeader(String name) {
        return receivedHeaders.get(name.toLowerCase(Locale.ROOT));
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private void respond(HttpExchange exchange) throws IOException {
        try (exchange) {
            lastPath = exchange.getRequestURI().getPath();
            lastBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            var requestHeaders = new HashMap<String, String>();
            exchange.getRequestHeaders().forEach((name, values) -> requestHeaders.put(name.toLowerCase(Locale.ROOT),
                    values.getFirst()));
            receivedHeaders = requestHeaders;
            headers.forEach(exchange.getResponseHeaders()::set);
            byte[] response = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, response.length);
            exchange.getResponseBody().write(response);
        }
    }
}
