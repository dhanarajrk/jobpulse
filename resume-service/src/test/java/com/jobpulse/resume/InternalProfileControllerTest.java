package com.jobpulse.resume;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** view=llm returns the PII-free tailor projection (spec 14.5); view=full returns name/country/contact for rendering (C2); default stays the slim DTO. */
class InternalProfileControllerTest {

    @Test
    void llmViewHasWorkHistoryAndNoContactDefaultStaysSlim() throws Exception {
        Profile profile = new Profile("Test User",
                new Contact("secret@example.com", "9999999999", "Bengaluru",
                        List.of(new Link("GitHub", "https://github.com/test"))),
                "Java Developer", 24, false, List.of("Java Developer"),
                List.of(new Skill("Java", "language", "advanced", "Built Java APIs")),
                List.of(new Education("B.Tech", "State University", 2018, 2022)),
                List.of(new ProjectEntry("Shop", List.of("Java"), "Shop service", List.of("Built shop"))),
                List.of(new WorkHistory("Software Engineer", "Acme", "2022-01", "2024-01", 24,
                        List.of("Built Java API"))),
                "IN", "Karnataka", List.of("Bengaluru"), List.of("Java"));
        ProfileService profiles = mock(ProfileService.class);
        UUID id = UUID.randomUUID();
        when(profiles.find(id)).thenReturn(profile);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new InternalProfileController(profiles)).build();

        mvc.perform(get("/internal/profiles/{id}?view=llm", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workHistory[0].company").value("Acme"))
                .andExpect(jsonPath("$.projects[0].name").value("Shop"))
                .andExpect(jsonPath("$.education[0].degree").value("B.Tech"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("secret@example.com"))))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("contact"))));

        mvc.perform(get("/internal/profiles/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workHistory").doesNotExist())
                .andExpect(jsonPath("$.contact").doesNotExist())
                .andExpect(jsonPath("$.skills[0].name").value("Java"));

        mvc.perform(get("/internal/profiles/{id}?view=full", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Test User"))
                .andExpect(jsonPath("$.country").value("IN"))
                .andExpect(jsonPath("$.contact.email").value("secret@example.com"))
                .andExpect(jsonPath("$.contact.phone").value("9999999999"))
                .andExpect(jsonPath("$.contact.location").value("Bengaluru"))
                .andExpect(jsonPath("$.contact.links[0].label").value("GitHub"))
                .andExpect(jsonPath("$.contact.links[0].url").value("https://github.com/test"))
                .andExpect(jsonPath("$.workHistory").doesNotExist())
                .andExpect(jsonPath("$.skills").doesNotExist());
    }
}
