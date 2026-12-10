package com.jobpulse.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** /dev/login exists only under the dev profile (its absence in prod is covered in SecurityApiTest). */
@WebMvcTest(controllers = DevLoginController.class)
@ActiveProfiles("dev")
@Import({SecurityConfig.class, TokenService.class, AppUserService.class, GoogleLoginSuccessHandler.class})
class DevLoginTest {

    @Autowired
    private MockMvc mockMvc;
    @MockBean
    private AppUserRepository users;
    @MockBean
    private RefreshTokenRepository refreshTokens;

    @BeforeEach
    void setUp() {
        when(users.findByGoogleSub("dev:dev@example.com"))
                .thenReturn(Optional.of(new AppUser(UUID.randomUUID(), "dev:dev@example.com",
                        "dev@example.com", "Dev User")));
        when(users.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));
        when(refreshTokens.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void devLoginSetsBothCookiesAndRedirectsToApp() throws Exception {
        var result = mockMvc.perform(get("/dev/login"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "http://localhost:5173"))
                .andReturn();
        String cookies = String.join(" ", result.getResponse().getHeaders("Set-Cookie"));
        assertThat(cookies).contains("access_token=", "refresh_token=", "HttpOnly");
    }
}
