package com.csee.swplus.mileage.portfolio.service;

import com.csee.swplus.mileage.portfolio.dto.GithubRepoCacheSyncResult;
import com.csee.swplus.mileage.portfolio.dto.RepoLanguageDto;
import com.csee.swplus.mileage.portfolio.entity.PortfolioGithubRepoCache;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GithubRepoCacheRefreshTest extends GithubPortfolioTestSupport {

    private static final long REPO_ID = 101L;

    @Test
    @DisplayName("without a token it syncs public repos and warns NO_GITHUB_TOKEN")
    void warnsWhenNoTokenIsLinked() {
        linkGithubWithoutToken();
        expectPublicRepoList(repoJson("portfolio-api", 3, false));

        GithubRepoCacheSyncResult result = portfolioService.refreshGithubRepositoriesCache(user);

        assertThat(result.getReposSynced()).isEqualTo(1);
        assertThat(result.getWarnings()).singleElement().asString().startsWith("NO_GITHUB_TOKEN: ");
    }

    @Test
    @DisplayName("a repo that is not cached yet is inserted with its GitHub metadata")
    void insertsNewRepo() {
        linkGithubWithoutToken();
        expectPublicRepoList(repoJson("portfolio-api", 3, false));

        portfolioService.refreshGithubRepositoriesCache(user);
        flushAndClear();

        assertThat(cachedRows()).singleElement().satisfies(row -> {
            assertThat(row.getRepoId()).isEqualTo(REPO_ID);
            assertThat(row.getName()).isEqualTo("portfolio-api");
            assertThat(row.getOwnerLogin()).isEqualTo(GITHUB_USERNAME);
            assertThat(row.getPrimaryLanguage()).isEqualTo("Java");
            assertThat(row.getStargazersCount()).isEqualTo(3);
            assertThat(row.getVisibility()).isEqualTo("public");
            assertThat(row.getLanguages()).isEmpty();
            assertThat(row.getGithubSyncedAt()).isNotNull();
        });
    }

    @Test
    @DisplayName("a repo that is already cached is updated in place and keeps its language breakdown")
    void updatesExistingRepo() {
        linkGithubWithoutToken();
        PortfolioGithubRepoCache existing = cachedRepo(REPO_ID, GITHUB_USERNAME, "old-name");
        existing.setStargazersCount(1);
        existing.setLanguages(Collections.singletonList(
                RepoLanguageDto.builder().name("Kotlin").percentage(100.0).build()));
        Long existingRowId = existing.getId();
        flushAndClear();
        expectPublicRepoList(repoJson("new-name", 9, false));

        portfolioService.refreshGithubRepositoriesCache(user);
        flushAndClear();

        assertThat(cachedRows()).singleElement().satisfies(row -> {
            assertThat(row.getId()).isEqualTo(existingRowId);
            assertThat(row.getName()).isEqualTo("new-name");
            assertThat(row.getStargazersCount()).isEqualTo(9);
            assertThat(row.getLanguages()).extracting(RepoLanguageDto::getName).containsExactly("Kotlin");
        });
    }

    @Test
    @DisplayName("with a token it calls /user/repos using the decrypted token and has no warnings")
    void usesDecryptedToken() {
        linkGithubWithToken();
        expectTokenProbe("repo, read:org");
        expectAuthenticatedRepoList(repoJson("secret-project", 0, true));

        GithubRepoCacheSyncResult result = portfolioService.refreshGithubRepositoriesCache(user);
        flushAndClear();

        assertThat(result.getReposSynced()).isEqualTo(1);
        assertThat(result.getWarnings()).isEmpty();
        assertThat(cachedRows()).singleElement()
                .extracting(PortfolioGithubRepoCache::getVisibility).isEqualTo("private");
    }

    @Test
    @DisplayName("a token without the repo scope adds a GITHUB_SCOPE warning")
    void warnsWhenRepoScopeIsMissing() {
        linkGithubWithToken();
        expectTokenProbe("read:user");
        expectAuthenticatedRepoList(repoJson("portfolio-api", 3, false));

        GithubRepoCacheSyncResult result = portfolioService.refreshGithubRepositoriesCache(user);

        assertThat(result.getReposSynced()).isEqualTo(1);
        assertThat(result.getWarnings()).singleElement().asString().startsWith("GITHUB_SCOPE: ");
    }

    @Test
    @DisplayName("a stored token that cannot be decrypted falls back to public repos with a warning")
    void fallsBackWhenTokenCannotBeDecrypted() {
        saveProfile(GITHUB_USERNAME, "not-a-valid-ciphertext");
        expectPublicRepoList(repoJson("portfolio-api", 3, false));

        GithubRepoCacheSyncResult result = portfolioService.refreshGithubRepositoriesCache(user);

        assertThat(result.getReposSynced()).isEqualTo(1);
        assertThat(result.getWarnings()).singleElement().asString().startsWith("GITHUB_TOKEN_UNAVAILABLE: ");
    }

    @Test
    @DisplayName("without a GitHub username nothing is fetched or cached")
    void warnsWhenUsernameIsMissing() {
        saveProfile(null, null);

        GithubRepoCacheSyncResult result = portfolioService.refreshGithubRepositoriesCache(user);

        assertThat(result.getReposSynced()).isZero();
        assertThat(result.getWarnings()).singleElement().asString().startsWith("NO_GITHUB_USERNAME: ");
        assertThat(cachedRows()).isEmpty();
    }

    private List<PortfolioGithubRepoCache> cachedRows() {
        return cacheRepository.findByPortfolio_Id(portfolio.getId());
    }

    private void expectPublicRepoList(String repo) {
        String url = API + "/users/" + GITHUB_USERNAME + "/repos?";
        github.expect(requestTo(startsWith(url)))
                .andExpect(queryParam("page", "1"))
                .andExpect(headerDoesNotExist(HttpHeaders.AUTHORIZATION))
                .andRespond(withSuccess("[" + repo + "]", MediaType.APPLICATION_JSON));
        github.expect(requestTo(startsWith(url)))
                .andExpect(queryParam("page", "2"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
    }

    private void expectAuthenticatedRepoList(String repo) {
        String url = API + "/user/repos?";
        github.expect(requestTo(startsWith(url)))
                .andExpect(queryParam("page", "1"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + GITHUB_TOKEN))
                .andRespond(withSuccess("[" + repo + "]", MediaType.APPLICATION_JSON));
        github.expect(requestTo(startsWith(url)))
                .andExpect(queryParam("page", "2"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
    }

    private void expectTokenProbe(String scopes) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-OAuth-Scopes", scopes);
        github.expect(requestTo(API + "/user"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + GITHUB_TOKEN))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON).headers(headers));
    }

    private static String repoJson(String name, int stars, boolean isPrivate) {
        return "{\"id\":" + REPO_ID + ",\"name\":\"" + name + "\",\"language\":\"Java\","
                + "\"private\":" + isPrivate + ",\"stargazers_count\":" + stars + ",\"forks_count\":0,"
                + "\"owner\":{\"login\":\"" + GITHUB_USERNAME + "\"}}";
    }
}
