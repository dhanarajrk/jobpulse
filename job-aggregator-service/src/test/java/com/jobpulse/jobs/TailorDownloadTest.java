package com.jobpulse.jobs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.jobpulse.common.OwnerResolver;
import com.jobpulse.common.dto.FullProfileDto;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Download endpoints (C2): stored resume + full profile render to one-page PDF/DOCX; other owner gets 404. */
class TailorDownloadTest {

    private final UUID owner = UUID.randomUUID();
    private final UUID profileId = UUID.randomUUID();
    private final UUID tailorId = UUID.randomUUID();

    private FullProfileDto fullProfile() {
        return new FullProfileDto("Dhanaraj Rajkumar", "IN",
                new FullProfileDto.Contact("dhanaraj@example.com", "+91 9999999999", "Bengaluru",
                        List.of(new FullProfileDto.Link("GitHub", "https://github.com/dhanaraj"))));
    }

    private TailorService service(TailorServiceTest.InMemoryTailorStore store, UUID currentOwner) {
        ProfileClient profiles = mock(ProfileClient.class);
        when(profiles.fetchFull(any())).thenReturn(fullProfile());
        OwnerResolver resolver = mock(OwnerResolver.class);
        when(resolver.currentOwnerId()).thenReturn(currentOwner);
        ObjectMapper mapper = JsonMapper.builder()
                .addModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule()).build();
        return new TailorService(mock(SearchService.class), profiles, mock(TailorClient.class), store, resolver,
                mapper);
    }

    @Test
    void downloadsRenderStoredResumeWithFullProfileAndOtherOwner404() throws Exception {
        TailorServiceTest.InMemoryTailorStore store = new TailorServiceTest.InMemoryTailorStore();
        store.tailored.put(tailorId, new TailorStore.Stored(owner, "cache-key",
                TailorServiceTest.response(tailorId), profileId));
        TailorService service = service(store, owner);

        var pdf = service.downloadPdf(tailorId);
        assertTrue(pdf.content().length > 4 && new String(pdf.content(), 0, 4).equals("%PDF"),
                "download is a real PDF");
        assertEquals("Dhanaraj_Rajkumar_Resume.pdf", pdf.fileName());
        assertEquals("application/pdf", pdf.contentType());

        var docx = service.downloadDocx(tailorId);
        assertTrue(docx.content().length > 2 && docx.content()[0] == 'P' && docx.content()[1] == 'K',
                "download is a real DOCX zip");
        assertEquals("Dhanaraj_Rajkumar_Resume.docx", docx.fileName());

        TailorService stranger = service(store, UUID.randomUUID());
        assertThrows(TailorNotFoundException.class, () -> stranger.downloadPdf(tailorId));
        assertThrows(TailorNotFoundException.class, () -> stranger.downloadDocx(tailorId));
        assertThrows(TailorNotFoundException.class, () -> service.downloadPdf(UUID.randomUUID()));

        MockMvc mvc = MockMvcBuilders.standaloneSetup(new TailorController(service)).build();
        mvc.perform(get("/api/tailored/{id}/resume.pdf", tailorId))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"Dhanaraj_Rajkumar_Resume.pdf\""));
        mvc.perform(get("/api/tailored/{id}/resume.docx", tailorId))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"Dhanaraj_Rajkumar_Resume.docx\""));

        MockMvc strangerMvc = MockMvcBuilders.standaloneSetup(new TailorController(stranger)).build();
        strangerMvc.perform(get("/api/tailored/{id}/resume.pdf", tailorId))
                .andExpect(status().isNotFound());
    }

    @Test
    void legacyStoredWithoutProfileIdStillDownloads() {
        TailorServiceTest.InMemoryTailorStore store = new TailorServiceTest.InMemoryTailorStore();
        store.tailored.put(tailorId, new TailorStore.Stored(owner, "cache-key",
                TailorServiceTest.response(tailorId)));
        var pdf = service(store, owner).downloadPdf(tailorId);
        assertTrue(new String(pdf.content(), 0, 4).equals("%PDF"));
        assertEquals("Resume.pdf", pdf.fileName());
    }
}
