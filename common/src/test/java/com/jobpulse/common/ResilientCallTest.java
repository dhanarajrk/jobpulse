package com.jobpulse.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

class ResilientCallTest {

    @Test
    void transientFailureIsRetriedAndThenSucceeds() {
        AtomicInteger attempts = new AtomicInteger();
        String result = new ResilientCall().call("test-service", () -> {
            if (attempts.incrementAndGet() < 3) {
                throw new ResourceAccessException("connection reset");
            }
            return "ok";
        });

        assertEquals("ok", result);
        assertEquals(3, attempts.get());
    }

    @Test
    void notFoundIsNotRetried() {
        AtomicInteger attempts = new AtomicInteger();
        RestClientResponseException notFound = new RestClientResponseException(
                "Not Found", HttpStatus.NOT_FOUND, "Not Found", null, new byte[0],
                java.nio.charset.StandardCharsets.UTF_8);

        assertThrows(RestClientResponseException.class, () -> new ResilientCall().call("test-service", () -> {
            attempts.incrementAndGet();
            throw notFound;
        }));
        assertEquals(1, attempts.get());
    }
}
