package com.jobpulse.notify;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Notification service (8084): saved searches and the daily digest. Own database: notify_db. */
@SpringBootApplication(scanBasePackages = "com.jobpulse")
@EnableScheduling
public class NotificationServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(NotificationServiceApplication.class, args);
    }
}
