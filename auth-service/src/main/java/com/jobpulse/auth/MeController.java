package com.jobpulse.auth;

import com.jobpulse.common.OwnerResolver;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me")
public class MeController {

    public record CurrentUser(UUID id, String email, String name) {
    }

    private final AppUserService userService;
    private final AccountService accountService;
    private final TokenService tokenService;
    private final OwnerResolver ownerResolver;

    public MeController(AppUserService userService, AccountService accountService,
            TokenService tokenService, OwnerResolver ownerResolver) {
        this.userService = userService;
        this.accountService = accountService;
        this.tokenService = tokenService;
        this.ownerResolver = ownerResolver;
    }

    @GetMapping
    public CurrentUser me() {
        AppUser user = currentUser();
        return new CurrentUser(user.getId(), user.getEmail(), user.getName());
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteMe(HttpServletResponse response) {
        accountService.deleteCurrentUser();
        tokenService.clearTokenCookies(response);
    }

    private AppUser currentUser() {
        return userService.findById(ownerResolver.currentOwnerId())
                .orElseThrow(() -> new InvalidTokenException("The signed-in user no longer exists."));
    }

    @ExceptionHandler(InvalidTokenException.class)
    ProblemDetail invalidToken(InvalidTokenException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, e.getMessage());
    }
}
