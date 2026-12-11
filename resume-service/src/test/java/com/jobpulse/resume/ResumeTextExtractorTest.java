package com.jobpulse.resume;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class ResumeTextExtractorTest {

    private final ResumeTextExtractor extractor = new ResumeTextExtractor();

    @Test
    void extractsPdfText() throws IOException {
        String text = extractor.extractRaw(ResumeFixtures.pdf("Java developer with Spring Boot"));

        assertThat(text).contains("Java developer").contains("Spring Boot");
    }

    @Test
    void extractsDocxText() throws IOException {
        String text = extractor.extractRaw(ResumeFixtures.docx("Skills: Java, Spring Boot, PostgreSQL"));

        assertThat(text).contains("Java").contains("Spring Boot").contains("PostgreSQL");
    }

    @Test
    void rejectsExecutableRenamedToPdf() {
        byte[] exe = {'M', 'Z', (byte) 0x90, 0, 3, 0, 0, 0};

        assertThatThrownBy(() -> extractor.extractRaw(exe))
                .isInstanceOfSatisfying(ResumeRejectedException.class,
                        error -> assertThat(error.status()).isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE));
    }

    @Test
    void rejectsCorruptPdf() {
        byte[] fake = "%PDF-1.7 not really a document".getBytes(StandardCharsets.US_ASCII);

        assertThatThrownBy(() -> extractor.extractRaw(fake))
                .isInstanceOfSatisfying(ResumeRejectedException.class,
                        error -> assertThat(error.status()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void rejectsFileOverFiveMegabytes() {
        byte[] huge = new byte[(int) ResumeTextExtractor.MAX_BYTES + 1];
        huge[0] = '%';
        huge[1] = 'P';
        huge[2] = 'D';
        huge[3] = 'F';

        assertThatThrownBy(() -> extractor.extractRaw(huge))
                .isInstanceOfSatisfying(ResumeRejectedException.class,
                        error -> assertThat(error.status()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE));
    }

    @Test
    void rejectsPdfOverTenPages() throws IOException {
        byte[] pdf = multiPagePdf(11);

        assertThatThrownBy(() -> extractor.extractRaw(pdf))
                .isInstanceOfSatisfying(ResumeRejectedException.class,
                        error -> assertThat(error.status()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE));
    }

    @Test
    void rejectsDocxWithTooManyEntries() throws IOException {
        byte[] docx = docxWithEntries(1_001);

        assertThatThrownBy(() -> extractor.extractRaw(docx))
                .isInstanceOfSatisfying(ResumeRejectedException.class,
                        error -> assertThat(error.status()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE));
    }

    private static byte[] multiPagePdf(int pages) throws IOException {
        try (org.apache.pdfbox.pdmodel.PDDocument document = new org.apache.pdfbox.pdmodel.PDDocument()) {
            for (int i = 0; i < pages; i++) {
                document.addPage(new org.apache.pdfbox.pdmodel.PDPage());
            }
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        }
    }

    private static byte[] docxWithEntries(int extraEntries) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(out)) {
            zip.putNextEntry(new java.util.zip.ZipEntry("word/document.xml"));
            zip.write("<w:document/>".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            for (int i = 0; i < extraEntries; i++) {
                zip.putNextEntry(new java.util.zip.ZipEntry("docProps/part" + i + ".xml"));
                zip.write(1);
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }

    @Test
    void leavesNoFileOnDisk() throws IOException {
        Set<String> before = tempFileNames();

        extractor.extractRaw(ResumeFixtures.pdf("Unique marker 8f14e45f"));

        assertThat(tempFileNames()).isEqualTo(before);
    }

    private static Set<String> tempFileNames() throws IOException {
        try (Stream<Path> files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files.map(path -> path.getFileName().toString()).collect(Collectors.toSet());
        }
    }
}
