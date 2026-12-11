package com.jobpulse.auth;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Auth service (8085): Google login, JWT issuing, users and refresh tokens. Own database: auth_db. */
@SpringBootApplication(scanBasePackages = "com.jobpulse")
@EnableScheduling
public class AuthServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(AuthServiceApplication.class, args);
    }
}
