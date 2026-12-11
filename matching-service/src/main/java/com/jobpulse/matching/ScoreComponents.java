package com.jobpulse.matching;

/** Points earned per component, each already capped at its weight from spec section 10. */
public record ScoreComponents(double skill, double title, double experience, double location, double freshness) {

    public double total() {
        return skill + title + experience + location + freshness;
    }
}
