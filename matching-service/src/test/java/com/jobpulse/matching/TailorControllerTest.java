package com.jobpulse.matching;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.jobpulse.common.dto.ScoreBreakdownDto;
import com.jobpulse.common.dto.TailorRequestDto;
import com.jobpulse.common.skills.SkillCatalog;
import com.jobpulse.common.skills.SkillMatcher;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** POST /internal/tailor with no AI configured returns the deterministic fallback (spec 14.8). */
class TailorControllerTest {

    @Test
    void tailorWithoutAiReturnsFallback() throws Exception {
        SkillCatalog catalog = new SkillCatalog(new JsonMapper());
        SkillMatcher skillMatcher = new SkillMatcher(catalog);
        KeywordMatcher matcher = new KeywordMatcher(catalog);
        TailorPostProcessor postProcessor = new TailorPostProcessor(skillMatcher, catalog, matcher);
        var jsonMapper = JsonMapper.builder()
                .addModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule()).build();
        var service = new TailorAgentService(List.of(), new KeywordExtractor(skillMatcher), matcher,
                postProcessor, jsonMapper, (io.micrometer.core.instrument.MeterRegistry) null);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new TailorController(service)).build();

        var request = new TailorRequestDto(KeywordMatcherTest.profile(), KeywordMatcherTest.job("Java role"),
                new ScoreBreakdownDto(60, 0, 0, 0, 0, 0, List.of("Java"), List.of()));
        mvc.perform(post("/internal/tailor").contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("deterministic_fallback"))
                .andExpect(jsonPath("$.verdict").value("APPLY_WITH_CHANGES"))
                .andExpect(jsonPath("$.tailorId").isNotEmpty())
                .andExpect(jsonPath("$.resume.experience[0].bullets[0]").value("Built Java API serving 5000 users"));
    }
}
