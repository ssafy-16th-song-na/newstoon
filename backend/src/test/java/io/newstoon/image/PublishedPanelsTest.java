package io.newstoon.image;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class PublishedPanelsTest {
    @Test
    void remoteReaderUsesPublicRoutesAndKeepsTheLocalFolderEmpty(@TempDir Path temp) throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var jpeg = MockPanel.render(1);
        var calls = new AtomicInteger();
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.incrementAndGet();
                String path = exchange.getRequestURI().getPath();
                if (path.contains("/redirect/")) {
                    exchange.getResponseHeaders().add("Location", "/images/toons/a/01.jpg");
                    exchange.sendResponseHeaders(302, -1);
                } else if (path.equals("/images/toons/a/01.jpg") || path.equals("/images/variants/b/01.jpg")) {
                    exchange.getResponseHeaders().add("Content-Type", "image/jpeg");
                    boolean head = exchange.getRequestMethod().equals("HEAD");
                    exchange.sendResponseHeaders(200, head ? -1 : jpeg.length);
                    if (!head) exchange.getResponseBody().write(jpeg);
                } else {
                    exchange.sendResponseHeaders(404, -1);
                }
            }
        });
        server.start();
        try {
            var store = new PanelStore(temp.resolve("unused").toString(), "http://127.0.0.1:" + server.getAddress().getPort());
            var urls = List.of("/images/toons/a/01.jpg", "/images/toons/a/02.jpg",
                    "/images/toons/a/03.jpg", "/images/toons/a/04.jpg");
            assertTrue(store.isComplete(urls));
            assertTrue(store.isComplete(urls));
            assertEquals(1, calls.get());
            assertTrue(store.hasVariant("b"));
            assertFalse(store.hasVariant("a"));
            assertArrayEquals(jpeg, store.read("a", "01.jpg"));
            assertArrayEquals(jpeg, store.readVariant("b", "01.jpg"));
            assertThrows(IOException.class, () -> store.read("redirect", "01.jpg"));
            assertThrows(IOException.class, () -> store.read("../a", "01.jpg"));
            assertThrows(IOException.class, () -> store.read("a", "../01.jpg"));
            assertEquals(6, calls.get());
            assertThrows(PanelException.class, () -> store.storePrepared(List.of(jpeg, jpeg, jpeg, jpeg)));
            assertFalse(Files.exists(temp.resolve("unused")));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void rejectsUnencryptedOrAmbiguousOrigins() {
        for (String origin : List.of("http://example.org", "file:///tmp", "https://a:b@example.org",
                "https://example.org/uploads", "https://example.org?url=x", "https://example.org/#x")) {
            assertThrows(IllegalArgumentException.class, () -> new PublishedPanels(origin));
        }
    }
}
