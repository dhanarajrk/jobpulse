package com.jobpulse.jobs;

public class TailorNotFoundException extends RuntimeException {

    public TailorNotFoundException(String detail) {
        super(detail);
    }
}
