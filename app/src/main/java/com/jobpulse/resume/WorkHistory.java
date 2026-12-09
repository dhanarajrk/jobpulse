package com.jobpulse.resume;

import java.util.List;

public record WorkHistory(
        String title,
        String company,
        String startDate,
        String endDate,
        int months,
        List<String> bullets) {

    public WorkHistory {
        bullets = bullets == null ? List.of() : List.copyOf(bullets);
    }
}
