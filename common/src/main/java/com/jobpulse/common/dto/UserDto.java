package com.jobpulse.common.dto;

import java.util.UUID;

/** The bits of an auth-service user other services may see (internal calls only). */
public record UserDto(UUID id, String email, String name) {
}
