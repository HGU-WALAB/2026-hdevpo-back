package com.csee.swplus.mileage.portfolio.service;

import com.csee.swplus.mileage.portfolio.dto.PutRepositoriesResultResponse;
import com.csee.swplus.mileage.portfolio.dto.RepoEntryRequest;
import com.csee.swplus.mileage.portfolio.entity.PortfolioRepoEntry;
import com.csee.swplus.mileage.portfolio.repository.PortfolioRepoEntryRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ResponseCreator;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class RepositorySelectionTest extends GithubPortfolioTestSupport {

    private static final String ORG = "octo-org";

    @Autowired
    private PortfolioRepoEntryRepository entryRepository;

    @Test
    @DisplayName("a repo without the user's commits is reported in skipped and not saved")
    void skipsRepoWithoutContribution() {
        linkGithubWithToken();
        cachedRepo(1L, ORG, "contributed");
        cachedRepo(2L, ORG, "not-contributed");
        expectCommitCheck("contributed", json("[{\"sha\":\"abc\"}]"));
        expectCommitCheck("not-contributed", json("[]"));
        expectMetadataLookup(1L);

        PutRepositoriesResultResponse result = put(select(1L), select(2L));

        assertThat(result.getSkipped()).containsExactly(ORG + "/not-contributed");
        assertThat(result.getWarnings()).isEmpty();
        assertThat(savedEntries()).extracting(PortfolioRepoEntry::getRepoId).containsExactly(1L);
    }

    @Test
    @DisplayName("without a token the repo is kept and a CONTRIBUTION_CHECK_SKIPPED warning gives the reason")
    void keepsRepoWhenThereIsNoToken() {
        linkGithubWithoutToken();
        cachedRepo(1L, ORG, "unverified");
        expectMetadataLookup(1L);

        PutRepositoriesResultResponse result = put(select(1L));

        assertUnverifiedButKept(result, 1L);
    }

    @Test
    @DisplayName("a GitHub error during the commit check keeps the repo with a warning")
    void keepsRepoWhenGithubFails() {
        linkGithubWithToken();
        cachedRepo(1L, ORG, "unverified");
        expectCommitCheck("unverified", withServerError());
        expectMetadataLookup(1L);

        PutRepositoriesResultResponse result = put(select(1L));

        assertUnverifiedButKept(result, 1L);
    }

    @Test
    @DisplayName("without a GitHub username repos are kept and NO_GITHUB_USERNAME is returned")
    void warnsWhenUsernameIsMissing() {
        saveProfile(null, null);
        expectMetadataLookup(1L);

        PutRepositoriesResultResponse result = put(select(1L));

        assertThat(result.getSkipped()).isEmpty();
        assertThat(result.getWarnings()).singleElement().asString().startsWith("NO_GITHUB_USERNAME: ");
        assertThat(savedEntries()).extracting(PortfolioRepoEntry::getRepoId).containsExactly(1L);
    }

    @Test
    @DisplayName("the request replaces the selection: omitted and hidden repos go, the rest follow request order")
    void replacesSelection() {
        saveProfile(null, null);
        existingEntry(1L, 0);
        existingEntry(2L, 1);
        existingEntry(3L, 2);
        flushAndClear();
        expectMetadataLookup(4L);
        expectMetadataLookup(1L);

        put(
                new RepoEntryRequest(4L, "New title", null, true),
                new RepoEntryRequest(1L, null, null, null),
                new RepoEntryRequest(3L, null, null, false));

        assertThat(savedEntries())
                .extracting(
                        PortfolioRepoEntry::getRepoId,
                        PortfolioRepoEntry::getDisplayOrder,
                        PortfolioRepoEntry::getCustomTitle)
                .containsExactly(tuple(4L, 0, "New title"), tuple(1L, 1, "Existing 1"));
    }

    private void assertUnverifiedButKept(PutRepositoriesResultResponse result, long repoId) {
        assertThat(result.getSkipped()).isEmpty();
        assertThat(result.getWarnings()).singleElement().asString()
                .startsWith("CONTRIBUTION_CHECK_SKIPPED: ")
                .contains("repo_id=" + repoId);
        assertThat(savedEntries()).extracting(PortfolioRepoEntry::getRepoId).containsExactly(repoId);
    }

    private PutRepositoriesResultResponse put(RepoEntryRequest... requests) {
        PutRepositoriesResultResponse result = portfolioService.putRepositories(user, Arrays.asList(requests));
        flushAndClear();
        return result;
    }

    private List<PortfolioRepoEntry> savedEntries() {
        return entryRepository.findByPortfolio_IdOrderByDisplayOrderAsc(portfolio.getId());
    }

    private void existingEntry(long repoId, int displayOrder) {
        entryRepository.save(PortfolioRepoEntry.builder()
                .portfolio(portfolio)
                .repoId(repoId)
                .customTitle("Existing " + repoId)
                .displayOrder(displayOrder)
                .build());
    }

    private void expectCommitCheck(String repoName, ResponseCreator response) {
        github.expect(requestTo(startsWith(API + "/repos/" + ORG + "/" + repoName + "/commits?")))
                .andExpect(queryParam("author", GITHUB_USERNAME))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + GITHUB_TOKEN))
                .andRespond(response);
    }

    /** Saved repos are enriched afterwards (best effort); an error here must not affect the result. */
    private void expectMetadataLookup(long repoId) {
        github.expect(requestTo(API + "/repositories/" + repoId)).andRespond(withServerError());
    }

    private static RepoEntryRequest select(long repoId) {
        return new RepoEntryRequest(repoId, null, null, true);
    }

    private static ResponseCreator json(String body) {
        return withSuccess(body, MediaType.APPLICATION_JSON);
    }
}
