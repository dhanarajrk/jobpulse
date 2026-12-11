package com.jobpulse.resume;

import com.jobpulse.common.Locations;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.skills.SkillCatalog;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class ProfileControllerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final CandidateProfileRepository repository = mock(CandidateProfileRepository.class);
    private final UUID ownerId = UUID.randomUUID();
    private final UUID profileId = UUID.randomUUID();
    private CandidateProfile entity;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() throws Exception {
        entity = new CandidateProfile(profileId, ownerId, objectMapper.writeValueAsString(sample()));
        when(repository.findById(profileId)).thenReturn(Optional.of(entity));
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        ProfileService service = new ProfileService(repository, () -> ownerId,
                new SkillCatalog(objectMapper), new Locations(objectMapper), objectMapper);
        mockMvc = MockMvcBuilders.standaloneSetup(new ProfileController(service)).build();
    }

    @Test
    void returnsTheProfileToItsOwner() throws Exception {
        mockMvc.perform(get("/api/profiles/{id}", profileId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Priya Sharma"))
                .andExpect(jsonPath("$.contact.email").value("priya@example.com"))
                .andExpect(jsonPath("$.skills[0].name").value("Java"));
    }

    @Test
    void anotherOwnerGets404OnGet() throws Exception {
        entity = new CandidateProfile(profileId, UUID.randomUUID(),
                objectMapper.writeValueAsString(sample()));
        when(repository.findById(profileId)).thenReturn(Optional.of(entity));

        mockMvc.perform(get("/api/profiles/{id}", profileId))
                .andExpect(status().isNotFound());
    }

    @Test
    void anotherOwnerGets404OnPut() throws Exception {
        entity = new CandidateProfile(profileId, UUID.randomUUID(),
                objectMapper.writeValueAsString(sample()));
        when(repository.findById(profileId)).thenReturn(Optional.of(entity));

        mockMvc.perform(put("/api/profiles/{id}", profileId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(sample())))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsAnInvalidBodyWithAProblemResponse() throws Exception {
        mockMvc.perform(put("/api/profiles/{id}", profileId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"skills\":[{\"name\":\"Java\",\"category\":\"nonsense\",\"level\":\"beginner\"}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void rejectsAnUnknownCountry() throws Exception {
        mockMvc.perform(put("/api/profiles/{id}", profileId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"country\":\"XX\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void normalizesSkillNamesOnSave() throws Exception {
        String body = """
                {"skills":[{"name":"Springboot","category":"framework","level":"advanced","evidence":"projects"}]}
                """;

        mockMvc.perform(put("/api/profiles/{id}", profileId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skills[0].name").value("Spring Boot"))
                .andExpect(jsonPath("$.skills[0].category").value("framework"))
                .andExpect(jsonPath("$.skills[0].level").value("advanced"));
    }

    @Test
    void savesTheUsersEdit() throws Exception {
        String body = objectMapper.writeValueAsString(new Profile("Priya Sharma", null, null, 0, true,
                List.of("Frontend Developer"), List.of(), List.of(), List.of(), List.of(),
                "IN", "Kerala", List.of("Kochi"), List.of()));

        mockMvc.perform(put("/api/profiles/{id}", profileId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.targetTitles[0]").value("Frontend Developer"))
                .andExpect(jsonPath("$.state").value("Kerala"));
    }

    private static Profile sample() {
        return new Profile(
                "Priya Sharma",
                new Contact("priya@example.com", null, "Bengaluru", List.of()),
                "Java Developer",
                6,
                true,
                List.of("Java Backend Developer"),
                List.of(new Skill("Java", "language", "intermediate", "Projects")),
                List.of(),
                List.of(),
                List.of(new WorkHistory("Software Engineer", "Acme", "2025-01", "2025-06", 6,
                        List.of("Built REST APIs"))),
                "IN",
                "Karnataka",
                List.of("Bengaluru"),
                List.of("java"));
    }
}
