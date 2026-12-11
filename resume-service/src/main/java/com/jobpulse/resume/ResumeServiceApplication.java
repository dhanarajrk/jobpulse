package com.jobpulse.resume;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Resume service (8081): upload, parse and store candidate profiles. Own database: resume_db. */
@SpringBootApplication(scanBasePackages = "com.jobpulse")
public class ResumeServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ResumeServiceApplication.class, args);
    }
}
