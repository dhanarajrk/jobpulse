package com.jobpulse.matching;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Matching service (8083): deterministic scoring only. Stateless, no database. */
@SpringBootApplication(scanBasePackages = "com.jobpulse")
public class MatchingServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(MatchingServiceApplication.class, args);
    }
}
