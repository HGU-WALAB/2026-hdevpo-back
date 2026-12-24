package com.csee.swplus.mileage.portfolio.service;

import com.csee.swplus.mileage.github.util.TokenEncryptionUtil;
import com.csee.swplus.mileage.portfolio.entity.Portfolio;
import com.csee.swplus.mileage.portfolio.entity.PortfolioGithubRepoCache;
import com.csee.swplus.mileage.portfolio.repository.PortfolioGithubRepoCacheRepository;
import com.csee.swplus.mileage.profile.entity.Profile;
import com.csee.swplus.mileage.profile.repository.ProfileRepository;
import com.csee.swplus.mileage.user.entity.Users;
import com.csee.swplus.mileage.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;

import javax.persistence.EntityManager;
import java.time.LocalDateTime;

/** Real service and H2 repositories, with the GitHub API replaced by {@link MockRestServiceServer}. */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
abstract class GithubPortfolioTestSupport {

    protected static final String API = "http://api.github.test";
    protected static final String GITHUB_USERNAME = "octocat";
    protected static final String GITHUB_TOKEN = "dummy-github-token";

    @Autowired
    protected PortfolioService portfolioService;
    @Autowired
    protected PortfolioGithubRepoCacheRepository cacheRepository;
    @Autowired
    protected EntityManager entityManager;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private ProfileRepository profileRepository;
    @Autowired
    private RestTemplate restTemplate;
    @Value("${github.token-encryption-key}")
    private String tokenEncryptionKey;

    protected MockRestServiceServer github;
    protected Users user;
    protected Portfolio portfolio;

    @BeforeEach
    void setUpUserAndGithub() {
        github = MockRestServiceServer.bindTo(restTemplate).ignoreExpectOrder(true).build();
        user = userRepository.save(Users.builder()
                .uniqueId("22000001")
                .name("Test Student")
                .email("student@example.test")
                .login_time(LocalDateTime.now())
                .build());
        portfolio = portfolioService.getOrCreatePortfolio(user);
    }

    @AfterEach
    void verifyGithubCalls() {
        github.verify();
    }

    protected void linkGithubWithToken() {
        saveProfile(GITHUB_USERNAME, TokenEncryptionUtil.encrypt(GITHUB_TOKEN, tokenEncryptionKey));
    }

    protected void linkGithubWithoutToken() {
        saveProfile(GITHUB_USERNAME, null);
    }

    protected void saveProfile(String githubUsername, String storedToken) {
        profileRepository.save(Profile.builder()
                .snum(user.getUniqueId())
                .githubUsername(githubUsername)
                .githubAccessToken(storedToken)
                .build());
    }

    protected PortfolioGithubRepoCache cachedRepo(long repoId, String owner, String name) {
        return cacheRepository.save(PortfolioGithubRepoCache.builder()
                .portfolio(portfolio)
                .repoId(repoId)
                .ownerLogin(owner)
                .name(name)
                .build());
    }

    /** Writes pending changes and detaches everything, so later reads come from the database. */
    protected void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }
}
