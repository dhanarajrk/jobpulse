package com.jobpulse.resume;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.ooxml.POIXMLException;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Verifies the real file type by magic bytes and extracts the text in memory. The text is
 * still raw here: the parser needs it to capture contact data before PII stripping.
 * Nothing is written to disk, so there is no upload file to clean up.
 */
@Component
public class ResumeTextExtractor {

    public static final long MAX_BYTES = 5L * 1024 * 1024;
    // Upload hardening (spec 22.1): DOCX is a zip — bound entries and total uncompressed size
    // before POI opens it, and cap PDF pages, so a crafted file cannot expand without limit.
    static final int MAX_DOCX_ENTRIES = 1_000;
    static final long MAX_DOCX_UNCOMPRESSED = 50L * 1024 * 1024;
    static final int MAX_PDF_PAGES = 10;
    private static final byte[] PDF_MAGIC = {'%', 'P', 'D', 'F'};

    public String extractRaw(byte[] file) {
        if (file == null || file.length == 0) {
            throw new ResumeRejectedException(HttpStatus.BAD_REQUEST, "The uploaded file is empty.");
        }
        if (file.length > MAX_BYTES) {
            throw new ResumeRejectedException(HttpStatus.PAYLOAD_TOO_LARGE, "The file is larger than 5 MB.");
        }
        if (startsWith(file, PDF_MAGIC)) {
            return readPdf(file);
        }
        if (isDocx(file)) {
            return readDocx(file);
        }
        throw new ResumeRejectedException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "Only PDF and DOCX files are accepted.");
    }

    private static boolean startsWith(byte[] file, byte[] magic) {
        if (file.length < magic.length) {
            return false;
        }
        for (int i = 0; i < magic.length; i++) {
            if (file[i] != magic[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean isDocx(byte[] file) {
        if (file.length < 4 || file[0] != 'P' || file[1] != 'K' || file[2] != 3 || file[3] != 4) {
            return false;
        }
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(file))) {
            byte[] buffer = new byte[8192];
            int entries = 0;
            long uncompressed = 0;
            boolean found = false;
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++entries > MAX_DOCX_ENTRIES) {
                    throw tooLarge("The DOCX file has too many entries.");
                }
                if ("word/document.xml".equals(entry.getName())) {
                    found = true;
                }
                int read;
                while ((read = zip.read(buffer)) != -1) {
                    uncompressed += read;
                    if (uncompressed > MAX_DOCX_UNCOMPRESSED) {
                        throw tooLarge("The DOCX file expands to more than 50 MB.");
                    }
                }
            }
            return found;
        } catch (IOException e) {
            return false;
        }
    }

    private static ResumeRejectedException tooLarge(String message) {
        return new ResumeRejectedException(HttpStatus.PAYLOAD_TOO_LARGE, message);
    }

    private static String readPdf(byte[] file) {
        try (PDDocument document = Loader.loadPDF(file)) {
            if (document.getNumberOfPages() > MAX_PDF_PAGES) {
                throw tooLarge("The PDF has more than 10 pages.");
            }
            return new PDFTextStripper().getText(document);
        } catch (IOException e) {
            throw new ResumeRejectedException(HttpStatus.BAD_REQUEST, "The PDF could not be read.");
        }
    }

    private static String readDocx(byte[] file) {
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(file));
                XWPFWordExtractor extractor = new XWPFWordExtractor(document)) {
            return extractor.getText();
        } catch (IOException | POIXMLException e) {
            throw new ResumeRejectedException(HttpStatus.BAD_REQUEST, "The DOCX file could not be read.");
        }
    }
}
