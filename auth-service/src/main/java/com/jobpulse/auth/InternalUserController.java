package com.jobpulse.auth;

import com.jobpulse.common.dto.UserDto;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Internal only (X-Internal-Key): the email/name other services need, e.g. for digest mail. */
@RestController
public class InternalUserController {

    private final AppUserRepository users;

    public InternalUserController(AppUserRepository users) {
        this.users = users;
    }

    @GetMapping("/internal/users/{id}")
    public UserDto user(@PathVariable UUID id) {
        AppUser user = users.findById(id).orElseThrow(() -> new UserNotFoundException(id));
        return new UserDto(user.getId(), user.getEmail(), user.getName());
    }

    @ExceptionHandler(UserNotFoundException.class)
    ProblemDetail userNotFound(UserNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "User not found.");
    }

    static class UserNotFoundException extends RuntimeException {
        UserNotFoundException(UUID id) {
            super("User " + id + " was not found.");
        }
    }
}
