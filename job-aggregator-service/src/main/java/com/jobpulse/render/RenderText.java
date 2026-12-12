package com.jobpulse.render;

import java.text.Normalizer;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

/** Text cleanup for rendering (spec 14.3): closest-ASCII replacement, numbers-first bullets, entry dates, file names. */
final class RenderText {

    static final PDType1Font HELVETICA = new PDType1Font(Standard14Fonts.FontName.HELVETICA);

    private static final Map<Character, Boolean> ENCODABLE = new ConcurrentHashMap<>();
    private static final Pattern YEAR_MONTH = Pattern.compile("^(\\d{4})-(\\d{1,2})$");
    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH);
    private static final Map<Character, String> FOLD = Map.ofEntries(
            Map.entry('ß', "ss"), Map.entry('Æ', "Ae"), Map.entry('æ', "ae"),
            Map.entry('Œ', "Oe"), Map.entry('œ', "oe"), Map.entry('Ø', "O"), Map.entry('ø', "o"),
            Map.entry('Ð', "D"), Map.entry('ð', "d"), Map.entry('Þ', "Th"), Map.entry('þ', "th"),
            Map.entry('Ł', "L"), Map.entry('ł', "l"), Map.entry('Đ', "D"), Map.entry('đ', "d"),
            Map.entry('ı', "i"), Map.entry('Ŋ', "N"), Map.entry('ŋ', "n"));

    private RenderText() {
    }

    /** Collapses whitespace and drops control characters; null becomes empty. */
    static String clean(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            out.append(Character.isISOControl(c) || c == 0xA0 ? ' ' : c);
        }
        return out.toString().replaceAll("\\s+", " ").trim();
    }

    static boolean hasNumber(String s) {
        if (s == null) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            if (Character.isDigit(s.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    /** Deterministic numbers-first order (spec 14.3 rule 6): bullets with a number keep their relative order and come first. */
    static List<String> numbersFirst(List<String> bullets) {
        List<String> numeric = new ArrayList<>();
        List<String> plain = new ArrayList<>();
        if (bullets != null) {
            for (String bullet : bullets) {
                String b = clean(bullet);
                if (!b.isEmpty()) {
                    (hasNumber(b) ? numeric : plain).add(b);
                }
            }
        }
        numeric.addAll(plain);
        return numeric;
    }

    /** `2024-11` becomes `Nov 2024`; anything else (already formatted, `Present`, a bare year) is kept as cleaned text. */
    static String month(String s) {
        String t = clean(s);
        var m = YEAR_MONTH.matcher(t);
        if (m.matches()) {
            try {
                return YearMonth.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))).format(MONTH_FMT);
            } catch (Exception e) {
                return t;
            }
        }
        return t;
    }

    /** Entry period for the pipe line: both ends, an open end becomes Present, a single value stands alone. */
    static String period(String start, String end) {
        String a = month(start);
        String b = month(end);
        if (!a.isEmpty() && !b.isEmpty()) {
            return a + " - " + b;
        }
        if (!a.isEmpty()) {
            return a + " - Present";
        }
        return b;
    }

    static String years(Integer startYear, Integer endYear) {
        String a = startYear == null ? "" : startYear.toString();
        String b = endYear == null ? "" : endYear.toString();
        if (!a.isEmpty() && !b.isEmpty()) {
            return a + " - " + b;
        }
        return a.isEmpty() ? b : a;
    }

    static String joinNonBlank(List<String> parts, String sep) {
        List<String> kept = new ArrayList<>();
        for (String part : parts) {
            if (part != null && !part.isBlank()) {
                kept.add(part.trim());
            }
        }
        return String.join(sep, kept);
    }

    /**
     * Makes a string encodable in Helvetica (WinAnsi): smart punctuation becomes ASCII, accents that the font
     * lacks are folded to their base letter, anything else (CJK, symbols) is dropped. The bullet and middot
     * are encodable and kept.
     */
    static String pdfSafe(String s) {
        String mapped = punctuation(s);
        StringBuilder out = new StringBuilder(mapped.length());
        for (int i = 0; i < mapped.length(); i++) {
            char c = mapped.charAt(i);
            if (c < 128 || encodable(c)) {
                out.append(c);
            } else {
                out.append(fold(c));
            }
        }
        return clean(out.toString());
    }

    /** DOCX/Arial holds full Unicode, so only punctuation is normalized and whitespace collapsed. */
    static String docxSafe(String s) {
        return clean(punctuation(s));
    }

    /** ASCII-only fold for file names: special letters expand (ß to ss), diacritics strip, everything else non-ASCII drops. */
    static String asciiFold(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 128) {
                out.append(c);
            } else {
                out.append(fold(c));
            }
        }
        return out.toString();
    }

    /** `{FirstName}_{LastName}_Resume.pdf`; one token gives `{Token}_Resume.pdf`, no name gives `Resume.pdf`. */
    static String fileName(String fullName, boolean pdf) {
        String ext = pdf ? ".pdf" : ".docx";
        List<String> tokens = new ArrayList<>();
        for (String token : asciiFold(fullName).split("[^A-Za-z]+")) {
            if (!token.isEmpty()) {
                tokens.add(Character.toUpperCase(token.charAt(0)) + token.substring(1));
            }
        }
        if (tokens.isEmpty()) {
            return "Resume" + ext;
        }
        if (tokens.size() == 1) {
            return tokens.get(0) + "_Resume" + ext;
        }
        return tokens.get(0) + "_" + tokens.get(tokens.size() - 1) + "_Resume" + ext;
    }

    /** Smart quotes/dashes/ellipsis/arrows become their ASCII equivalents in both formats. */
    private static String punctuation(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == 0xA0 || c == 0x2007 || c == 0x202F || Character.isWhitespace(c)) {
                out.append(' ');
                continue;
            }
            switch (c) {
                case '‘', '‚', '‛', '’', 'ʼ' -> out.append('\'');
                case '“', '„', '”' -> out.append('"');
                case '–', '—', '―', '−' -> out.append('-');
                case '…' -> out.append("...");
                case '→' -> out.append("->");
                case '·', '•' -> out.append(c);
                default -> out.append(Character.isISOControl(c) || c == 0xFEFF ? ' ' : c);
            }
        }
        return out.toString();
    }

    // PDFBox hasGlyph lies for U+2022, but encode() (WinAnsi) accepts it; encode() is the honest test.
    private static boolean encodable(char c) {
        return ENCODABLE.computeIfAbsent(c, ch -> {
            try {
                HELVETICA.encode(String.valueOf(ch));
                return true;
            } catch (Exception e) {
                return false;
            }
        });
    }

    private static String fold(char c) {
        String special = FOLD.get(c);
        if (special != null) {
            return special;
        }
        if (Character.isWhitespace(c)) {
            return " ";
        }
        String stripped = Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < stripped.length(); i++) {
            char d = stripped.charAt(i);
            if (d < 128 && (Character.isLetterOrDigit(d) || d == ' ')) {
                out.append(d);
            }
        }
        return out.toString();
    }
}
