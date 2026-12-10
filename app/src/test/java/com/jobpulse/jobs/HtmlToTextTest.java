package com.jobpulse.jobs;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class HtmlToTextTest {

    @Test
    void unescapesDoubleEncodedGreenhouseContentAndStripsTags() {
        String html = "&amp;lt;p&amp;gt;Java &amp;amp; Spring Boot&amp;lt;/p&amp;gt;";
        assertThat(HtmlToText.toPlainText(html)).isEqualTo("Java & Spring Boot");
    }

    @Test
    void collapsesWhitespaceAndComments() {
        assertThat(HtmlToText.toPlainText("<!-- note --> <p>  Hello   world </p>"))
                .isEqualTo("Hello world");
    }
}
