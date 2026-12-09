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
 * Verifies the real file type by magic bytes, extracts the text in memory and strips PII.
 * Nothing is written to disk, so there is no upload file to clean up.
 */
@Component
public class ResumeTextExtractor {

    public static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final byte[] PDF_MAGIC = {'%', 'P', 'D', 'F'};

    private final PiiStripper piiStripper;

    public ResumeTextExtractor(PiiStripper piiStripper) {
        this.piiStripper = piiStripper;
    }

    public String extract(byte[] file) {
        if (file == null || file.length == 0) {
            throw new ResumeRejectedException(HttpStatus.BAD_REQUEST, "The uploaded file is empty.");
        }
        if (file.length > MAX_BYTES) {
            throw new ResumeRejectedException(HttpStatus.PAYLOAD_TOO_LARGE, "The file is larger than 5 MB.");
        }
        String text;
        if (startsWith(file, PDF_MAGIC)) {
            text = readPdf(file);
        } else if (isDocx(file)) {
            text = readDocx(file);
        } else {
            throw new ResumeRejectedException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "Only PDF and DOCX files are accepted.");
        }
        return piiStripper.strip(text);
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
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if ("word/document.xml".equals(entry.getName())) {
                    return true;
                }
            }
            return false;
        } catch (IOException e) {
            return false;
        }
    }

    private static String readPdf(byte[] file) {
        try (PDDocument document = Loader.loadPDF(file)) {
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
