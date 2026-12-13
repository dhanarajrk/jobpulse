package com.jobpulse.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jobpulse.common.dto.FullProfileDto;
import com.jobpulse.common.dto.TailorResponseDto;
import java.io.ByteArrayInputStream;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;

/**
 * Format 4 rendering (spec 14.3/C2): short/normal/very-long fixtures each fit exactly one page, the PDF text
 * passes the notepad test (section order, one-line contact, entry line, numbers first), no images/tables/text
 * boxes, Letter for US and A4 for IN, ASCII file names, and no AI/client dependency in the renderer.
 */
class ResumeRendererTest {

    private final ResumeRenderer renderer = new ResumeRenderer();

    private static FullProfileDto profile(String country) {
        return new FullProfileDto("Dhanaraj Rajkumar", country,
                new FullProfileDto.Contact("dhanaraj@example.com", "+91 9999999999", "Bengaluru",
                        List.of(new FullProfileDto.Link("GitHub", "https://github.com/dhanaraj"),
                                new FullProfileDto.Link("LinkedIn", "https://linkedin.com/in/dhanaraj"),
                                new FullProfileDto.Link("Portfolio", "https://dhanaraj.dev"))));
    }

    private static TailorResponseDto.Resume shortResume() {
        return new TailorResponseDto.Resume("Software Engineer | Java",
                "Java developer with 2 years of experience building REST APIs.",
                List.of(new TailorResponseDto.SkillGroup("Languages", List.of("Java"))),
                List.of(new TailorResponseDto.Experience("Software Engineer", "Acme", "2022-01", "2024-01",
                        List.of("Built Java APIs", "Served 5000 users daily"))),
                List.of(new TailorResponseDto.Project("Shop", List.of("Java"), List.of("Built shop checkout"))),
                List.of(new TailorResponseDto.Education("B.Tech", "State University", 2018, 2022)));
    }

    private static TailorResponseDto.Resume normalResume() {
        return new TailorResponseDto.Resume("Software Engineer 1 | Java · Spring Boot",
                "Software Engineer with 3 years of experience building Java and Spring Boot services "
                        + "for high-traffic products, with a focus on clean APIs and reliable delivery.",
                List.of(new TailorResponseDto.SkillGroup("Languages", List.of("Java", "SQL")),
                        new TailorResponseDto.SkillGroup("Frameworks", List.of("Spring Boot", "JUnit")),
                        new TailorResponseDto.SkillGroup("Tools", List.of("Git", "Docker", "Redis"))),
                List.of(new TailorResponseDto.Experience("Software Engineer", "Acme", "2022-01", "2024-01",
                                List.of("Built REST APIs for customers",
                                        "Served 5000 users daily with 99.9% uptime",
                                        "Wrote unit tests for the API layer")),
                        new TailorResponseDto.Experience("Junior Developer", "Beta Labs", "2021-06", "2021-12",
                                List.of("Fixed production bugs in the billing module",
                                        "Reduced support tickets by 12% in one quarter"))),
                List.of(new TailorResponseDto.Project("Shop", List.of("Java", "Spring Boot"),
                                List.of("Built checkout service handling 200 orders per day"),
                                "Jan 2024 - Jun 2024", List.of("https://github.com/dhanaraj/shop")),
                        new TailorResponseDto.Project("Chat", List.of("WebSocket"),
                                List.of("Built real-time chat for 300 concurrent users"))),
                List.of(new TailorResponseDto.Education("B.Tech", "State University", 2018, 2022)));
    }

    private static TailorResponseDto.Resume veryLongResume() {
        List<TailorResponseDto.Experience> experience = new ArrayList<>();
        for (int e = 0; e < 5; e++) {
            List<String> bullets = new ArrayList<>();
            for (int b = 0; b < 10; b++) {
                bullets.add("Delivered backend feature number " + b + " for product line " + e
                        + ", improving throughput by " + (b * 3 + 5) + "% across "
                        + (b + 2) + " services while working with the platform team on reliability");
            }
            experience.add(new TailorResponseDto.Experience("Engineer " + e, "Company " + e,
                    "20" + (15 + e) + "-01", "20" + (17 + e) + "-06", bullets));
        }
        List<TailorResponseDto.Project> projects = new ArrayList<>();
        for (int p = 0; p < 8; p++) {
            List<String> bullets = new ArrayList<>();
            for (int b = 0; b < 6; b++) {
                bullets.add("Built project component " + b + " serving " + (p * 100 + b * 10)
                        + " requests per minute for internal users of the platform");
            }
            projects.add(new TailorResponseDto.Project("Project " + p, List.of("Java", "Redis"), bullets));
        }
        List<TailorResponseDto.SkillGroup> skills = new ArrayList<>();
        for (int s = 0; s < 6; s++) {
            List<String> items = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                items.add("Skill" + s + "Item" + i);
            }
            skills.add(new TailorResponseDto.SkillGroup("Group " + s, items));
        }
        return new TailorResponseDto.Resume("Software Engineer 1 | Java · Spring Boot · Redis",
                ("Seasoned software engineer with a long track record of shipping reliable backend services. "
                        + "Known for careful API design, measured performance work and calm incident handling. "
                        + "Has led delivery across several product teams and enjoys mentoring junior engineers. ")
                        .repeat(3),
                skills, experience, projects,
                List.of(new TailorResponseDto.Education("B.Tech", "State University", 2010, 2014),
                        new TailorResponseDto.Education("M.Tech", "Institute of Technology", 2014, 2016)));
    }

    @Test
    void allFixturesFitExactlyOnePage() throws Exception {
        for (TailorResponseDto.Resume resume : List.of(shortResume(), normalResume(), veryLongResume())) {
            byte[] pdf = renderer.toPdf(resume, profile("IN"));
            try (PDDocument doc = Loader.loadPDF(pdf)) {
                assertEquals(1, doc.getNumberOfPages(), "PDF must be exactly one page");
            }
            RenderPlan docxPlan = RenderPlan.build(resume, profile("IN"), List.of(), false);
            assertTrue(docxPlan.fits(), "DOCX plan must fit one page");
            byte[] docx = renderer.toDocx(resume, profile("IN"));
            try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(docx))) {
                assertFalse(doc.getParagraphs().isEmpty(), "DOCX must have content");
            }
        }
    }

    @Test
    void notepadTestSectionsInOrderContactOneLineEntryLineNumbersFirst() throws Exception {
        byte[] pdf = renderer.toPdf(normalResume(), profile("IN"));
        String text;
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            text = new PDFTextStripper().getText(doc);
        }
        int summary = text.indexOf("SUMMARY");
        int skills = text.indexOf("SKILLS");
        int experience = text.indexOf("EXPERIENCE");
        int projects = text.indexOf("PROJECTS");
        int education = text.indexOf("EDUCATION");
        assertTrue(summary >= 0 && skills > summary && experience > skills && projects > experience
                && education > projects, "sections in order:\n" + text);

        boolean contactLineIntact = text.lines().anyMatch(line -> line.contains("dhanaraj@example.com")
                && line.contains("+91 9999999999") && line.contains("Bengaluru"));
        assertTrue(contactLineIntact, "contact line on one line:\n" + text);

        assertTrue(text.contains("Acme | Software Engineer | Jan 2022 - Jan 2024"),
                "entry line Company | Title | Start - End:\n" + text);
        assertTrue(text.contains("Jan 2024 - Jun 2024") && text.contains("github.com/dhanaraj/shop"),
                "project line carries dates and links:\n" + text);
        assertTrue(text.contains("•"), "bullets use the bullet character:\n" + text);
        assertTrue(text.indexOf("Served 5000 users") < text.indexOf("Built REST APIs"),
                "numbers-first bullet order:\n" + text);
        assertTrue(text.indexOf("Dhanaraj Rajkumar") >= 0 && text.indexOf("Dhanaraj Rajkumar") < summary,
                "header comes before Summary:\n" + text);
    }

    @Test
    void veryLongKeepsEducationAtLeastTwoBulletsAndAtMostThreeProjects() {
        RenderPlan plan = RenderPlan.build(veryLongResume(), profile("IN"), List.of("Java"), true);
        assertTrue(plan.fits(), "very long resume must be fitted to one page");
        assertFalse(plan.educationLines.isEmpty(), "Education is never dropped");
        assertTrue(plan.educationLines.stream().anyMatch(line -> line.contains("State University")));
        for (RenderPlan.Entry entry : plan.experience) {
            assertTrue(entry.bullets.size() >= 2, "experience entries keep at least 2 bullets");
        }
        assertTrue(plan.projects.size() <= 3, "projects beyond three are trimmed on overflow");
    }

    @Test
    void pdfHasNoImagesAndDocxNoTablesOrTextBoxes() throws Exception {
        byte[] pdf = renderer.toPdf(normalResume(), profile("IN"));
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            for (int i = 0; i < doc.getNumberOfPages(); i++) {
                var resources = doc.getPage(i).getResources();
                for (var name : resources.getXObjectNames()) {
                    assertFalse(resources.getXObject(name) instanceof PDImageXObject,
                            "PDF must contain no image objects");
                }
            }
        }
        byte[] docx = renderer.toDocx(normalResume(), profile("IN"));
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(docx))) {
            assertTrue(doc.getTables().isEmpty(), "DOCX must contain no tables");
            assertFalse(doc.getDocument().xmlText().contains("txbxContent"),
                    "DOCX must contain no text boxes");
            String joined = String.join("\n", doc.getParagraphs().stream().map(p -> p.getText()).toList());
            assertTrue(joined.indexOf("SUMMARY") < joined.indexOf("SKILLS")
                    && joined.indexOf("SKILLS") < joined.indexOf("EXPERIENCE")
                    && joined.indexOf("EXPERIENCE") < joined.indexOf("PROJECTS")
                    && joined.indexOf("PROJECTS") < joined.indexOf("EDUCATION"),
                    "DOCX sections in order:\n" + joined);
            assertTrue(joined.contains("•"), "DOCX bullets use the bullet character");
        }
    }

    @Test
    void letterForUsA4ForIn() throws Exception {
        try (PDDocument doc = Loader.loadPDF(renderer.toPdf(normalResume(), profile("US")))) {
            assertEquals(612.0, doc.getPage(0).getMediaBox().getWidth(), 0.5, "US gets Letter");
        }
        try (PDDocument doc = Loader.loadPDF(renderer.toPdf(normalResume(), profile("IN")))) {
            assertEquals(595.28, doc.getPage(0).getMediaBox().getWidth(), 0.5, "IN gets A4");
        }
        try (XWPFDocument doc = new XWPFDocument(
                new ByteArrayInputStream(renderer.toDocx(normalResume(), profile("US"))))) {
            long w = new BigDecimal(String.valueOf(
                    doc.getDocument().getBody().getSectPr().getPgSz().getW())).longValue();
            assertEquals(12240, w, "US DOCX gets Letter width in twips");
            long margin = new BigDecimal(String.valueOf(
                    doc.getDocument().getBody().getSectPr().getPgMar().getLeft())).longValue();
            assertEquals(1008, margin, "0.7in margins");
        }
    }

    @Test
    void fileNameCases() {
        assertEquals("Dhanaraj_Rajkumar_Resume.pdf", ResumeRenderer.fileName("Dhanaraj Rajkumar", true));
        assertEquals("Dhanaraj_Rajkumar_Resume.docx", ResumeRenderer.fileName("Dhanaraj Rajkumar", false));
        assertEquals("Jose_Garcia_Resume.pdf", ResumeRenderer.fileName("José García", true));
        assertEquals("Lukasz_Zolwik_Resume.pdf", ResumeRenderer.fileName("Łukasz Żółwik", true));
        assertEquals("Mary_Jones_Resume.pdf", ResumeRenderer.fileName("Mary Ann Smith Jones", true));
        assertEquals("Madonna_Resume.pdf", ResumeRenderer.fileName("Madonna", true));
        assertEquals("Resume.pdf", ResumeRenderer.fileName(null, true));
        assertEquals("Resume.docx", ResumeRenderer.fileName("  ", false));
        String name = ResumeRenderer.fileName("José Łódź", true);
        assertTrue(name.chars().allMatch(c -> c < 128), "file name is ASCII only: " + name);
    }

    @Test
    void unencodableCharsBecomeClosestAscii() throws Exception {
        TailorResponseDto.Resume resume = new TailorResponseDto.Resume("Engineer — “Lead”",
                "Built 日本語 services with café-quality ‘dash’ – shipped 42 releases → production",
                List.of(new TailorResponseDto.SkillGroup("Languages", List.of("Java"))),
                List.of(new TailorResponseDto.Experience("Engineer", "Acme", "2022-01", null,
                        List.of("Led 日本語 team of 5 engineers", "Shipped 42 releases"))),
                List.of(), List.of(new TailorResponseDto.Education("B.Tech", "State University", 2018, 2022)));
        String text;
        try (PDDocument doc = Loader.loadPDF(renderer.toPdf(resume, profile("IN")))) {
            text = new PDFTextStripper().getText(doc);
        }
        assertTrue(text.contains("\"Lead\""), "smart quotes become ASCII:\n" + text);
        assertTrue(text.contains("Engineer -"), "em dash becomes ASCII hyphen:\n" + text);
        assertTrue(text.contains("Acme | Engineer | Jan 2022 - Present"),
                "open-ended period uses Present:\n" + text);

        byte[] docx = renderer.toDocx(resume, profile("IN"));
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(docx))) {
            String joined = String.join("\n", doc.getParagraphs().stream().map(p -> p.getText()).toList());
            assertTrue(joined.contains("日本語"), "DOCX keeps Unicode text:\n" + joined);
        }
    }

    @Test
    void renderingMakesNoAiCall() {
        for (Field field : ResumeRenderer.class.getDeclaredFields()) {
            String type = field.getType().getName();
            assertFalse(type.contains("Client") || type.contains("Service") || type.contains("Ai"),
                    "renderer must not depend on any client/AI service: " + type);
        }
        assertEquals(0, ResumeRenderer.class.getDeclaredConstructors()[0].getParameterCount(),
                "renderer is constructed with no collaborators");
    }
}
