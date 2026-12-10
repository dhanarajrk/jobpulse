package com.jobpulse.jobs;

import java.util.List;

/** Per-source progress while a search streams (spec 11 SSE events, minus `done`). */
public interface SourceListener {

    void started(String source);

    void jobs(String source, List<Job> jobs);

    void error(String source, String message);
}
