package com.jobpulse.auth;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Dev-only shortcut login so the flow can be tried without Google credentials. Absent in prod. */
@RestController
@Profile("dev")
public class DevLoginController {

    private final AppUserService userService;
    private final TokenService tokenService;
    private final AuthProperties properties;

    public DevLoginController(AppUserService userService, TokenService tokenService,
            AuthProperties properties) {
        this.userService = userService;
        this.tokenService = tokenService;
        this.properties = properties;
    }

    @GetMapping("/dev/login")
    public void login(@RequestParam(defaultValue = "dev@example.com") String email,
            @RequestParam(defaultValue = "Dev User") String name,
            HttpServletResponse response) throws IOException {
        AppUser user = userService.upsertGoogleUser("dev:" + email, email, name);
        tokenService.setTokenCookies(response, tokenService.startFamily(user));
        response.sendRedirect(properties.appBaseUrl());
    }
}
