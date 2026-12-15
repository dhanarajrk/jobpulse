package com.jobpulse.resume;

/** A non-success HTTP answer from a provider. 429/503 are cooldown signals in the chain. */
public class AiHttpException extends RuntimeException {

    private final int status;

    public AiHttpException(String provider, int status) {
        super("Provider " + provider + " answered HTTP " + status + ".");
        this.status = status;
    }

    public int status() {
        return status;
    }
}
