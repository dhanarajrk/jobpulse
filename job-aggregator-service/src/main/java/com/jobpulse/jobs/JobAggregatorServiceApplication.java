package com.jobpulse.jobs;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Job aggregator service (8082): fetch, normalize and stream jobs. State lives in Redis, no database. */
@SpringBootApplication(scanBasePackages = "com.jobpulse")
public class JobAggregatorServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(JobAggregatorServiceApplication.class, args);
    }
}
