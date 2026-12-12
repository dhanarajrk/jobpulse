package com.jobpulse.render;

import com.jobpulse.common.dto.FullProfileDto;
import com.jobpulse.common.dto.TailorResponseDto;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.util.Matrix;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTBody;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPageMar;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPageSz;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSectPr;
import org.springframework.stereotype.Component;

/**
 * Renders a stored tailored resume to a one-page PDF (PDFBox/Helvetica) or DOCX (POI/Arial), Format 4
 * (spec 14.3): single column, black text, no tables/text boxes/images. Pure local work — no AI call, no I/O
 * besides the returned bytes, so rendering is deterministic for a given stored resume and profile.
 */
@Component
public class ResumeRenderer {

    private static final PDFont HELVETICA = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private static final PDFont HELVETICA_BOLD = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private static final String BULLET = "•";

    public byte[] toPdf(TailorResponseDto tailored, FullProfileDto profile) {
        List<String> covered = tailored == null || tailored.keywords() == null
                ? List.of() : tailored.keywords().covered();
        return toPdfInternal(tailored == null ? null : tailored.resume(), profile, covered);
    }

    public byte[] toPdf(TailorResponseDto.Resume resume, FullProfileDto profile) {
        return toPdfInternal(resume, profile, List.of());
    }

    public byte[] toDocx(TailorResponseDto tailored, FullProfileDto profile) {
        List<String> covered = tailored == null || tailored.keywords() == null
                ? List.of() : tailored.keywords().covered();
        return toDocxInternal(tailored == null ? null : tailored.resume(), profile, covered);
    }

    public byte[] toDocx(TailorResponseDto.Resume resume, FullProfileDto profile) {
        return toDocxInternal(resume, profile, List.of());
    }

    /** `{FirstName}_{LastName}_Resume.pdf`/`.docx`, ASCII only (spec 14.3 rule 7). */
    public static String fileName(String fullName, boolean pdf) {
        return RenderText.fileName(fullName, pdf);
    }

    private byte[] toPdfInternal(TailorResponseDto.Resume resume, FullProfileDto profile, List<String> covered) {
        RenderPlan plan = RenderPlan.build(resume, profile, covered, true);
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage(new PDRectangle((float) plan.page.widthPt(), (float) plan.page.heightPt()));
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.setNonStrokingColor(Color.BLACK);
                double cursor = plan.page.heightPt() - RenderPlan.MARGIN_PT;
                double bottom = RenderPlan.MARGIN_PT;
                boolean stop = false;
                for (RenderPlan.Line line : plan.lines()) {
                    if (stop) {
                        break;
                    }
                    cursor -= plan.before(line.kind());
                    PDFont font = plan.bold(line.kind()) ? HELVETICA_BOLD : HELVETICA;
                    float size = (float) plan.sizeOf(line.kind());
                    List<String> segments = plan.wrap(line);
                    for (int i = 0; i < segments.size(); i++) {
                        cursor -= plan.leading(line.kind());
                        if (cursor < bottom) {
                            stop = true;
                            break;
                        }
                        if (line.kind() == RenderPlan.Kind.BULLET && i == 0) {
                            draw(cs, font, size, RenderPlan.MARGIN_PT, cursor, BULLET);
                        }
                        double x = RenderPlan.MARGIN_PT
                                + (line.kind() == RenderPlan.Kind.BULLET ? RenderPlan.BULLET_INDENT_PT : 0);
                        draw(cs, font, size, x, cursor, segments.get(i));
                    }
                    cursor -= plan.after(line.kind());
                }
            }
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Could not render resume PDF", e);
        }
    }

    private static void draw(PDPageContentStream cs, PDFont font, float size, double x, double y, String text)
            throws IOException {
        cs.beginText();
        cs.setFont(font, size);
        cs.setTextMatrix(new Matrix(1, 0, 0, 1, (float) x, (float) y));
        cs.showText(text);
        cs.endText();
    }

    private byte[] toDocxInternal(TailorResponseDto.Resume resume, FullProfileDto profile, List<String> covered) {
        RenderPlan plan = RenderPlan.build(resume, profile, covered, false);
        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            setupPage(doc, plan.page);
            for (RenderPlan.Line line : plan.lines()) {
                XWPFParagraph paragraph = doc.createParagraph();
                paragraph.setSpacingBefore((int) Math.round(plan.before(line.kind()) * 20));
                paragraph.setSpacingAfter((int) Math.round(plan.after(line.kind()) * 20));
                boolean bullet = line.kind() == RenderPlan.Kind.BULLET;
                if (bullet) {
                    paragraph.setIndentationLeft((int) Math.round(RenderPlan.BULLET_INDENT_PT * 20));
                    paragraph.setIndentationHanging((int) Math.round(RenderPlan.BULLET_INDENT_PT * 20));
                }
                XWPFRun run = paragraph.createRun();
                run.setFontFamily("Arial");
                run.setFontSize(plan.sizeOf(line.kind()));
                run.setBold(plan.bold(line.kind()));
                run.setColor("000000");
                run.setText(bullet ? BULLET + " " + line.text() : line.text());
            }
            doc.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Could not render resume DOCX", e);
        }
    }

    /** A4/Letter page with 0.7in margins via the section properties (XWPFDocument has no section API). */
    private static void setupPage(XWPFDocument doc, RenderPlan.PageSpec page) {
        CTBody body = doc.getDocument().getBody();
        CTSectPr sectPr = body.getSectPr() == null ? body.addNewSectPr() : body.getSectPr();
        CTPageSz pageSize = sectPr.getPgSz() == null ? sectPr.addNewPgSz() : sectPr.getPgSz();
        pageSize.setW(BigInteger.valueOf(page.widthDxa()));
        pageSize.setH(BigInteger.valueOf(page.heightDxa()));
        CTPageMar margins = sectPr.getPgMar() == null ? sectPr.addNewPgMar() : sectPr.getPgMar();
        BigInteger margin = BigInteger.valueOf(Math.round(RenderPlan.MARGIN_PT * 20));
        margins.setTop(margin);
        margins.setRight(margin);
        margins.setBottom(margin);
        margins.setLeft(margin);
    }
}
