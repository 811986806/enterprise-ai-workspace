package com.workspace.backend;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(properties = {
    "spring.ai.deepseek.api-key=fixture-only",
    "spring.http.clients.read-timeout=750ms",
    "ticket-draft.timeout=8s"
})
@ActiveProfiles("deepseek")
class DeepSeekTransportTests {
    private static final CountDownLatch RELEASE_RESPONSE = new CountDownLatch(1);
    private static final AtomicInteger REQUESTS = new AtomicInteger();
    private static HttpServer upstream;

    @Autowired ChatService service;

    @DynamicPropertySource
    static void localUpstream(DynamicPropertyRegistry registry) throws IOException {
        upstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        upstream.createContext("/chat/completions", exchange -> {
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                REQUESTS.incrementAndGet();
                RELEASE_RESPONSE.await(12, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        });
        upstream.start();
        registry.add("spring.ai.deepseek.base-url", () -> "http://127.0.0.1:" + upstream.getAddress().getPort());
    }

    @AfterAll
    static void stopUpstream() {
        RELEASE_RESPONSE.countDown();
        if (upstream != null) upstream.stop(0);
    }

    @Test
    void transportReadTimeoutStopsWaitingBeforeTheApplicationDeadlineWithoutRetry() {
        var failure = assertThrows(ChatService.DraftFailure.class,
            () -> service.createDraft("虚构工单：设备无法连接。"));
        assertEquals(ChatService.Failure.MODEL_REQUEST_FAILED, failure.failure());
        assertEquals(1, REQUESTS.get());
    }
}
