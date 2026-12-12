package com.workspace.backend;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "server.address=127.0.0.1", "spring.ai.model.chat=none"
})
class TicketDraftHttpTests {
    @LocalServerPort int port;

    @Test
    void rejectsOversizedBodiesWithAndWithoutContentLength() throws Exception {
        var oversized = ("{\"customerMessage\":\"test\"}" + " ".repeat(64 * 1024)).getBytes(StandardCharsets.UTF_8);
        assertError(send("application/json", HttpRequest.BodyPublishers.ofByteArray(oversized)),
            413, "REQUEST_TOO_LARGE");
        assertError(send("application/json", HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(oversized))),
            413, "REQUEST_TOO_LARGE");
    }

    @Test
    void acceptsTheBodyByteBoundaryAndAnEscapedUnicodeMessageAtTheCharacterLimit() throws Exception {
        var json = "{\"customerMessage\":\"" + ("\\" + "uD83D" + "\\" + "uDE00").repeat(4_000) + "\"}";
        var atLimit = json + " ".repeat(64 * 1024 - json.length());
        assertError(send("application/json", HttpRequest.BodyPublishers.ofString(atLimit)),
            503, "MODEL_NOT_CONFIGURED");
    }

    @Test
    void identifiesInvalidJsonAndWrongMediaWithoutExposingRequestContent() throws Exception {
        for (var invalid : new String[] {"", "{\"customerMessage\":", "{\"customerMessage\":123}",
                "{\"customerMessage\":\"synthetic\"} {}"}) {
            assertError(send("application/json", HttpRequest.BodyPublishers.ofString(invalid)), 400, "INVALID_REQUEST");
        }
        assertError(send("text/plain", HttpRequest.BodyPublishers.ofString("synthetic message")),
            415, "UNSUPPORTED_REQUEST_MEDIA_TYPE");
        assertError(send(null, HttpRequest.BodyPublishers.noBody()), 415, "UNSUPPORTED_REQUEST_MEDIA_TYPE");
    }

    private HttpResponse<String> send(String contentType, HttpRequest.BodyPublisher body) throws Exception {
        try (var client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()) {
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/ticket-drafts"))
                .timeout(Duration.ofSeconds(5)).POST(body);
            if (contentType != null) {
                request.header("Content-Type", contentType);
            }
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    private void assertError(HttpResponse<String> response, int status, String code) {
        assertEquals(status, response.statusCode());
        assertEquals("no-store", response.headers().firstValue("cache-control").orElseThrow());
        assertEquals("application/json", response.headers().firstValue("content-type").orElseThrow());
        assertEquals("{\"code\":\"" + code + "\"}", response.body());
    }
}
