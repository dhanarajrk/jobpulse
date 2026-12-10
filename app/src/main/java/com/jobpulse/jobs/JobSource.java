package com.jobpulse.jobs;

import java.util.List;

/** One job source (official API or public ATS endpoint). */
public interface JobSource {
    String id();

    boolean supports(SearchRequest req);

    List<RawJob> fetch(SearchRequest req);

    /** True when the location text mentions "remote" (case-insensitive, word boundary). */
    static boolean isRemote(String text) {
        return text != null && java.util.regex.Pattern.compile("(?i)\\bremote\\b").matcher(text).find();
    }
}
