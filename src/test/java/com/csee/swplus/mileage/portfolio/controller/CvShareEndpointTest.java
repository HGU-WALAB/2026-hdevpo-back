package com.csee.swplus.mileage.portfolio.controller;

import com.csee.swplus.mileage.portfolio.entity.PortfolioCv;
import com.csee.swplus.mileage.portfolio.repository.PortfolioCvRepository;
import com.csee.swplus.mileage.user.entity.Users;
import com.csee.swplus.mileage.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Every request goes through the real security filter chain without any login. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CvShareEndpointTest {

    private static final String SHARE_ID = "1234567890";
    private static final String HTML = "<html><body>이력서 본문</body></html>";
    private static final String HTML_UTF8 = "text/html;charset=UTF-8";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PortfolioCvRepository cvRepository;

    private Users user;

    @BeforeEach
    void setUp() {
        user = userRepository.save(Users.builder()
                .uniqueId("22000001")
                .name("Test Student")
                .email("student@example.test")
                .login_time(LocalDateTime.now())
                .build());
    }

    @Test
    @DisplayName("200: a public CV returns exactly the stored HTML")
    void publicCvWithHtml() throws Exception {
        saveCv(true, HTML, false);

        requestShare(SHARE_ID)
                .andExpect(status().isOk())
                .andExpect(content().contentType(HTML_UTF8))
                .andExpect(content().string(HTML));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    @DisplayName("204: a public CV without generated HTML has no body")
    void publicCvWithoutHtml(String html) throws Exception {
        saveCv(true, html, false);

        requestShare(SHARE_ID)
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
    }

    @Test
    @DisplayName("403: a private CV returns the notice page and does not leak its HTML")
    void privateCv() throws Exception {
        saveCv(false, HTML, false);

        requestShare(SHARE_ID)
                .andExpect(status().isForbidden())
                .andExpect(content().contentType(HTML_UTF8))
                .andExpect(content().string(containsString("비공개입니다")))
                .andExpect(content().string(not(containsString("이력서 본문"))));
    }

    @Test
    @DisplayName("404: a token that matches no CV")
    void unknownToken() throws Exception {
        saveCv(true, HTML, false);

        expectNotFoundPage("9999999999");
    }

    @Test
    @DisplayName("404: a deleted CV is no longer shared even if it was public")
    void deletedCv() throws Exception {
        saveCv(true, HTML, true);

        expectNotFoundPage(SHARE_ID);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1234567", "1234567890123", "abcdefghij"})
    @DisplayName("404: a token that is not 8 to 12 digits")
    void malformedToken(String token) throws Exception {
        expectNotFoundPage(token);
    }

    private void expectNotFoundPage(String token) throws Exception {
        requestShare(token)
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(HTML_UTF8))
                .andExpect(content().string(containsString("이력서를 찾을 수 없습니다")));
    }

    private ResultActions requestShare(String token) throws Exception {
        return mockMvc.perform(get("/api/portfolio/share/cv/{token}/html", token));
    }

    private void saveCv(boolean isPublic, String html, boolean isDeleted) {
        cvRepository.saveAndFlush(PortfolioCv.builder()
                .user(user)
                .title("Backend CV")
                .publicToken(SHARE_ID)
                .isPublic(isPublic)
                .htmlContent(html)
                .isDeleted(isDeleted)
                .build());
    }
}
