package com.jobpulse.jobs;

/** HTML to plain text, without adding a library. */
public final class HtmlToText {
    private HtmlToText() {
    }

    public static String toPlainText(String html) {
        if (html == null || html.isBlank()) {
            return "";
        }
        String unescaped = unescape(unescape(html));
        unescaped = unescaped.replaceAll("(?s)<!--.*?-->", "");
        unescaped = unescaped.replaceAll("<[^>]*>", "");
        String text = unescape(unescaped).trim();
        return text.replaceAll("\\s+", " ");
    }

    private static String unescape(String value) {
        return value
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&");
    }
}
