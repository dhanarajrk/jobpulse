package com.jobpulse.notify;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class UnsubscribeTokenServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private final UUID searchId = UUID.randomUUID();

    private UnsubscribeTokenService service(Instant at, String key) {
        NotifyProperties props = new NotifyProperties("http://localhost:5173", "digest@localhost", 50, key);
        return new UnsubscribeTokenService(props, Clock.fixed(at, ZoneOffset.UTC));
    }

    @Test
    void validTokenReturnsSavedSearchId() {
        String token = service(NOW, "test-secret").createToken(searchId);
        assertEquals(searchId, service(NOW, "test-secret").verify(token));
    }

    @Test
    void expiredTokenIsRejected() {
        String token = service(NOW, "test-secret").createToken(searchId);
        assertThrows(InvalidUnsubscribeTokenException.class,
                () -> service(NOW.plusSeconds(366L * 24 * 3600), "test-secret").verify(token));
    }

    @Test
    void tamperedTokenIsRejected() {
        String token = service(NOW, "test-secret").createToken(searchId);
        String tampered = token.substring(0, token.length() - 1) + (token.endsWith("A") ? "B" : "A");
        assertThrows(InvalidUnsubscribeTokenException.class,
                () -> service(NOW, "test-secret").verify(tampered));
        assertThrows(InvalidUnsubscribeTokenException.class,
                () -> service(NOW, "wrong-secret").verify(token));
        assertThrows(InvalidUnsubscribeTokenException.class,
                () -> service(NOW, "test-secret").verify("not-a-token"));
    }

    @Test
    void missingSigningKeyFailsClosed() {
        assertThrows(IllegalStateException.class, () -> service(NOW, "").createToken(searchId));
        assertThrows(InvalidUnsubscribeTokenException.class, () -> service(NOW, "").verify("x.y"));
    }
}
