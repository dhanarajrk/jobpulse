package com.jobpulse.notify;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Service;

/**
 * Signed unsubscribe tokens (spec 21.4): HMAC-SHA256 over "{id}.{expiryEpochSec}", 1-year expiry.
 * shortcut: expiry epoch in payload is enough for A11; upgrade to a versioned format only if tokens ever change shape.
 */
@Service
public class UnsubscribeTokenService {

    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();

    private final NotifyProperties props;
    private final Clock clock;

    public UnsubscribeTokenService(NotifyProperties props, Clock clock) {
        this.props = props;
        this.clock = clock;
    }

    public String createToken(UUID savedSearchId) {
        if (props.signingKey() == null || props.signingKey().isBlank()) {
            throw new IllegalStateException("UNSUBSCRIBE_SIGNING_KEY is not configured");
        }
        long expiry = clock.instant().plus(Duration.ofDays(365)).getEpochSecond();
        String payload = savedSearchId + "." + expiry;
        return B64.encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + "." + sign(payload);
    }

    /** Returns the saved search id from a valid, unexpired token; anything else throws. */
    public UUID verify(String token) throws InvalidUnsubscribeTokenException {
        try {
            if (token == null || token.isBlank() || props.signingKey() == null || props.signingKey().isBlank()) {
                throw new InvalidUnsubscribeTokenException();
            }
            String[] parts = token.split("\\.", -1);
            if (parts.length != 2) {
                throw new InvalidUnsubscribeTokenException();
            }
            String payload = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
            String expected = sign(payload);
            if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                    parts[1].getBytes(StandardCharsets.UTF_8))) {
                throw new InvalidUnsubscribeTokenException();
            }
            String[] fields = payload.split("\\.", -1);
            if (fields.length != 2 || Long.parseLong(fields[1]) < clock.instant().getEpochSecond()) {
                throw new InvalidUnsubscribeTokenException();
            }
            return UUID.fromString(fields[0]);
        } catch (InvalidUnsubscribeTokenException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new InvalidUnsubscribeTokenException();
        }
    }

    private String sign(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(props.signingKey().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return B64.encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Could not sign unsubscribe token", e);
        }
    }
}
