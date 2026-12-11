package com.jobpulse.common;

import java.util.UUID;

/**
 * The only source of the current owner id. Controllers and repositories never read
 * the owner from anywhere else. A10 replaces the anonymous session id with the JWT subject.
 */
public interface OwnerResolver {

    UUID currentOwnerId();
}
