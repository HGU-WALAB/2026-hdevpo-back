package com.csee.swplus.mileage.portfolio.service;

import com.csee.swplus.mileage.profile.entity.Profile;
import com.csee.swplus.mileage.profile.repository.ProfileRepository;
import com.csee.swplus.mileage.user.entity.Users;
import com.csee.swplus.mileage.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/** The generated portfolio page (blueStyle): every bio line once, and contact icons that need no emoji font. */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class PortfolioHtmlExportLayoutTest {

    @Autowired
    private UserRepository userRepository;
    @Autowired
    private ProfileRepository profileRepository;
    @Autowired
    private PortfolioService portfolioService;
    @Autowired
    private PortfolioHtmlExportService htmlExportService;

    private Users user;

    @BeforeEach
    void setUp() {
        user = userRepository.save(Users.builder()
                .uniqueId("22000002")
                .name("Demo Student")
                .email("demo.student@example.test")
                .login_time(LocalDateTime.now())
                .build());
        profileRepository.save(Profile.builder()
                .snum("22000002")
                .githubLink("https://github.com/example-student")
                .build());
    }

    private String exportWithBio(String bio) {
        portfolioService.updateBio(user, bio, null, null);
        return htmlExportService.generateHtml(user);
    }

    private static int count(String html, String text) {
        int n = 0;
        for (int i = html.indexOf(text); i >= 0; i = html.indexOf(text, i + text.length())) {
            n++;
        }
        return n;
    }

    @Test
    @DisplayName("a one-line bio is shown once, in ABOUT ME, with no role line or chip")
    void oneLineBioShownOnce() {
        String html = exportWithBio("Builds APIs whose data flow you can see");

        assertThat(count(html, "Builds APIs whose data flow you can see")).isEqualTo(1);
        assertThat(html).contains("ABOUT ME");
        assertThat(html).doesNotContain("<div class=\"role\">");
        assertThat(html).doesNotContain("<div class=\"summary-chip\">");
    }

    @Test
    @DisplayName("a two-line bio: first line is the role, second is ABOUT ME, no chip")
    void twoLineBio() {
        String html = exportWithBio("Backend developer\nBuilds APIs whose data flow you can see");

        assertThat(html).contains("<div class=\"role\">Backend developer</div>");
        assertThat(html).doesNotContain("<div class=\"summary-chip\">");
        assertThat(count(html, "Builds APIs whose data flow you can see")).isEqualTo(1);
    }

    @Test
    @DisplayName("a three-line bio: role, chip and ABOUT ME each get their own line, none repeated")
    void threeLineBio() {
        String html = exportWithBio("Backend developer\nOne-line summary\nLonger about text.");

        assertThat(html).contains("<div class=\"role\">Backend developer</div>");
        assertThat(html).contains("<div class=\"summary-chip\"><span>One-line summary</span></div>");
        assertThat(count(html, "One-line summary")).isEqualTo(1);
        assertThat(count(html, "Longer about text.")).isEqualTo(1);
    }

    @Test
    @DisplayName("contact icons are inline SVG, not emoji, and the pill label does not wrap")
    void contactIconsAndPill() {
        String html = exportWithBio("Bio");

        assertThat(html).doesNotContain("📧").doesNotContain("🐙").doesNotContain("🔗");
        assertThat(html).contains(PortfolioHtmlExportService.ICON_MAIL);
        assertThat(html).contains(PortfolioHtmlExportService.ICON_CODE);
        assertThat(html).contains("<span>GitHub</span>");
        assertThat(html).contains(".link-chip>span:first-child{flex:none;white-space:nowrap;}");
        assertThat(html).doesNotContain("word-break:break-all");
    }
}
