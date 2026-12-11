package com.jobpulse.resume;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;

class PiiStripperTest {

    private final PiiStripper stripper = new PiiStripper();

    @Test
    void removesEmailPhoneAndProfileLinks() {
        String cleaned = stripper.strip("""
                Jane Doe
                jane.doe@example.com
                +91 98765 43210
                https://github.com/janedoe
                linkedin.com/in/janedoe
                Skills: Java, Spring Boot, SQL
                """);

        assertThat(cleaned).doesNotContain("jane.doe", "98765", "github", "linkedin");
        assertThat(cleaned).contains("Jane Doe", "Java", "Spring Boot", "SQL");
    }

    @Test
    void removesStreetAddressButKeepsCityStateAndCountry() {
        String cleaned = stripper.strip("""
                Jane Doe
                Flat 4B, Sunrise Apartments, 12 MG Road
                Bengaluru, Karnataka 560001
                India
                """);

        assertThat(cleaned).doesNotContain("Flat", "Apartments", "MG Road", "560001");
        assertThat(cleaned).contains("Bengaluru", "Karnataka", "India");
    }

    @Test
    void keepsProjectEducationAndLocationText() {
        String text = """
                Projects: Built a flat file parser processing 500000 records
                Education: B.Tech, 2019 - 2023
                Skills: Cross-functional leadership, PostgreSQL
                """;

        assertThat(stripper.strip(text))
                .contains("flat file parser", "500000", "B.Tech", "2019 - 2023", "PostgreSQL");
    }

    @Test
    void removesIndianPhoneVariants() {
        assertThat(stripper.strip("+91 98765 43210")).doesNotContain("98765");
        assertThat(stripper.strip("9876543210")).isEmpty();
        assertThat(stripper.strip("080-12345678")).isEmpty();
    }
}
