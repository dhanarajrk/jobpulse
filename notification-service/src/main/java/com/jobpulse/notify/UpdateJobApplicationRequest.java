package com.jobpulse.notify;

/** Status one of WAITING_FOR_REPLY, INTERVIEWING, SELECTED, NOT_SELECTED. */
public record UpdateJobApplicationRequest(String status) {
}
