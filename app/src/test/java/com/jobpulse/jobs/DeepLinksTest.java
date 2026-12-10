package com.jobpulse.jobs;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class DeepLinksTest {

    @Test
    void buildsPrefilteredLinksForAllFourPortals() {
        Map<String, String> links = new DeepLinks()
                .build("Java Backend Developer Java", "Karnataka", 7, "IN").stream()
                .collect(Collectors.toMap(PortalLink::portal, PortalLink::url));

        assertThat(links.keySet()).containsExactlyInAnyOrder("linkedin", "indeed", "naukri", "foundit");
        assertThat(links.get("linkedin")).isEqualTo(
                "https://www.linkedin.com/jobs/search/?keywords=Java%20Backend%20Developer%20Java"
                        + "&location=Karnataka&f_TPR=r604800");
        assertThat(links.get("indeed")).isEqualTo(
                "https://in.indeed.com/jobs?q=Java%20Backend%20Developer%20Java&l=Karnataka&fromage=7");
        assertThat(links.get("naukri")).isEqualTo(
                "https://www.naukri.com/java-backend-developer-java-jobs"
                        + "?k=Java%20Backend%20Developer%20Java&l=Karnataka&jobAge=7");
        assertThat(links.get("foundit")).isEqualTo(
                "https://www.foundit.in/srp/results?query=Java%20Backend%20Developer%20Java"
                        + "&locations=Karnataka&jobFreshness=7");
    }

    @Test
    void mapsFreshnessDaysToLinkedInSeconds() {
        PortalLink linkedin = new DeepLinks().build("Java", "Bengaluru", 1, "IN").stream()
                .filter(link -> link.portal().equals("linkedin")).findFirst().orElseThrow();

        assertThat(linkedin.url()).contains("f_TPR=r86400");
    }
}
