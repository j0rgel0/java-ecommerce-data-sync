package dev.orderflow;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MarketplaceClientTest {
    @Test void aMissingCursorFieldCannotBeMistakenForAnExplicitEndOfFeed() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/orders", exchange -> {
            try (exchange) {
                var bytes = """
                    {"rows":["ORD,1,BAG,2,5.00,1.20,0.10,USD,2026-06-07"]}
                    """.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        try {
            var client = new MarketplaceClient("http://127.0.0.1:" + server.getAddress().getPort());
            var failure = assertThrows(MarketplaceClient.UpstreamFailure.class,
                () -> client.get("PARTIAL", "", 1));
            assertEquals(502, failure.status);
        } finally {
            server.stop(0);
        }
    }
}
