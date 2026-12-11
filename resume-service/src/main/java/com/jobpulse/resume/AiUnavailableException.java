package com.jobpulse.resume;

/** No provider in the chain produced a valid profile within the budget. */
public class AiUnavailableException extends RuntimeException {

    public AiUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
