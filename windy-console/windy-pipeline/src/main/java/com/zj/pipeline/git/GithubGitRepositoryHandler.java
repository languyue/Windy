package com.zj.pipeline.git;

import com.fasterxml.jackson.databind.JsonNode;
import com.google.common.collect.Maps;
import com.zj.common.enums.GitType;
import com.zj.contract.interaction.git.CommitMessage;
import com.zj.contract.interaction.git.GitAccessInfo;
import com.zj.contract.interaction.git.GitPullRequest;
import com.zj.contract.interaction.git.GitPullRequestCreate;
import com.zj.contract.interaction.git.GitPullRequestReview;
import com.zj.contract.interaction.git.IGitRepositoryHandler;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.support.json.ContractJson;
import com.zj.pipeline.entity.vo.GithubBranchVo;
import com.zj.pipeline.entity.vo.GithubRepositoryVo;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Response;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Component
public class GithubGitRepositoryHandler implements IGitRepositoryHandler {

    private final GitRequestProxy gitRequestProxy;

    public GithubGitRepositoryHandler(GitRequestProxy gitRequestProxy) {
        this.gitRequestProxy = gitRequestProxy;
    }

    @Override
    public String gitType() {
        return GitType.Github.name();
    }

    @Override
    public void createBranch(String branchName, GitAccessInfo accessInfo) {
        try {
            String baseBranchSHA = getBaseBranchSHA(accessInfo);
            boolean result = createBranch(baseBranchSHA, branchName, accessInfo);
            log.info("create branch = {} result={}", branchName, result);
            if (!result) {
                throw new ApiException(ErrorCode.CREATE_BRANCH_ERROR);
            }
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            log.info("create github branch error", e);
            throw new ApiException(ErrorCode.CREATE_BRANCH_ERROR);
        }
    }

    @Override
    public void deleteBranch(String branchName, GitAccessInfo accessInfo) {
        String url = repoUrl(accessInfo) + "/git/refs/heads/" + branchName;
        String result = gitRequestProxy.delete(url, exchangeHeaders(accessInfo));
        log.info("delete github branch result={}", result);
    }

    @Override
    public List<String> listBranch(GitAccessInfo accessInfo) {
        String url = repoUrl(accessInfo) + "/branches?per_page=100";
        String result = gitRequestProxy.get(url, exchangeHeaders(accessInfo));
        List<GithubBranchVo> githubBranchVos = ContractJson.readList(result, GithubBranchVo.class);
        return Optional.ofNullable(githubBranchVos).map(branch ->
                        branch.stream().map(GithubBranchVo::getName).collect(Collectors.toList()))
                .orElseGet(ArrayList::new);
    }

    @Override
    public List<CommitMessage> getBranchCommits(String branch, GitAccessInfo accessInfo) {
        if (StringUtils.isBlank(branch)) {
            return Collections.emptyList();
        }
        String url = repoUrl(accessInfo) + "/commits?sha=" + encodeQuery(branch) + "&per_page=20";
        String result = gitRequestProxy.get(url, exchangeHeaders(accessInfo));
        List<CommitMessage> commits = new ArrayList<>();
        for (JsonNode node : readArrayNodes(result)) {
            String sha = text(node, "sha");
            JsonNode commitNode = node.path("commit");
            CommitMessage commit = new CommitMessage();
            commit.setCommitId(sha);
            commit.setShortId(sha != null && sha.length() > 7 ? sha.substring(0, 7) : sha);
            commit.setMessage(text(commitNode, "message"));
            String authorName = text(commitNode.path("author"), "name");
            if (StringUtils.isBlank(authorName)) {
                authorName = text(node.path("author"), "login");
            }
            commit.setCommitUser(authorName);
            commit.setCommitTime(parseTime(text(commitNode.path("author"), "date")));
            commits.add(commit);
        }
        return commits;
    }

    private static HashMap<String, String> exchangeHeaders(GitAccessInfo accessInfo) {
        HashMap<String, String> hashMap = Maps.newHashMap();
        hashMap.put("Authorization", "Bearer " + accessInfo.getAccessToken());
        hashMap.put("X-GitHub-Api-Version", "2022-11-28");
        hashMap.put("Accept", "application/vnd.github+json");
        return hashMap;
    }

    @Override
    public void checkRepository(GitAccessInfo accessInfo) {
        String result = gitRequestProxy.get(repoUrl(accessInfo), exchangeHeaders(accessInfo));
        GithubRepositoryVo githubRepositoryVo = ContractJson.read(result, GithubRepositoryVo.class);
        if (Objects.isNull(githubRepositoryVo)) {
            throw new ApiException(ErrorCode.REPO_NOT_EXIST);
        }
        log.info("get github repository result= {}", result);
    }

    @Override
    public GitPullRequest createPullRequest(GitPullRequestCreate create, GitAccessInfo accessInfo) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", create.getTitle());
        body.put("head", create.getSourceBranch());
        body.put("base", create.getTargetBranch());
        body.put("body", Objects.toString(create.getDescription(), ""));
        if (Boolean.TRUE.equals(create.getDraft())) {
            body.put("draft", true);
        }
        String result = gitRequestProxy.post(repoUrl(accessInfo) + "/pulls", ContractJson.write(body),
                exchangeHeaders(accessInfo));
        return parsePullRequest(ContractJson.readTree(result), accessInfo);
    }

    @Override
    public GitPullRequest getPullRequest(Integer number, GitAccessInfo accessInfo) {
        String result = gitRequestProxy.get(repoUrl(accessInfo) + "/pulls/" + number, exchangeHeaders(accessInfo));
        return parsePullRequest(ContractJson.readTree(result), accessInfo);
    }

    @Override
    public GitPullRequest findOpenPullRequest(String sourceBranch, GitAccessInfo accessInfo) {
        String head = accessInfo.getOwner() + ":" + sourceBranch;
        String url = repoUrl(accessInfo) + "/pulls?state=open&per_page=100&head=" + encodeQuery(head);
        String result = gitRequestProxy.get(url, exchangeHeaders(accessInfo));
        for (JsonNode node : readArrayNodes(result)) {
            String headRef = text(node.path("head"), "ref");
            if (Objects.equals(sourceBranch, headRef)) {
                return parsePullRequest(node, accessInfo);
            }
        }
        return null;
    }

    @Override
    public GitPullRequest closePullRequest(Integer number, GitAccessInfo accessInfo) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("state", "closed");
        String result = gitRequestProxy.patch(repoUrl(accessInfo) + "/pulls/" + number,
                ContractJson.write(body), exchangeHeaders(accessInfo));
        return parsePullRequest(ContractJson.readTree(result), accessInfo);
    }

    @Override
    public GitPullRequest mergePullRequest(Integer number, String commitTitle, String commitMessage,
            GitAccessInfo accessInfo) {
        Map<String, Object> body = new LinkedHashMap<>();
        if (StringUtils.isNotBlank(commitTitle)) {
            body.put("commit_title", commitTitle);
        }
        if (StringUtils.isNotBlank(commitMessage)) {
            body.put("commit_message", commitMessage);
        }
        String result = gitRequestProxy.put(repoUrl(accessInfo) + "/pulls/" + number + "/merge",
                ContractJson.write(body), exchangeHeaders(accessInfo));
        JsonNode mergedNode = ContractJson.readTree(result);
        boolean merged = mergedNode == null || mergedNode.path("merged").asBoolean(true);
        if (!merged) {
            throw new ApiException(ErrorCode.REQUEST_GIT_SERVER_FAILED);
        }
        GitPullRequest pullRequest = getPullRequest(number, accessInfo);
        if (Objects.isNull(pullRequest)) {
            pullRequest = new GitPullRequest();
            pullRequest.setNumber(number);
        }
        pullRequest.setState(GitPullRequest.STATE_MERGED);
        pullRequest.setMerged(true);
        if (StringUtils.isBlank(pullRequest.getMergeCommitSha()) && mergedNode != null) {
            pullRequest.setMergeCommitSha(text(mergedNode, "sha"));
        }
        return pullRequest;
    }

    @Override
    public List<GitPullRequestReview> listPullRequestReviews(Integer number, GitAccessInfo accessInfo) {
        List<GitPullRequestReview> reviews = new ArrayList<>();
        for (int page = 1; page <= 10; page++) {
            String url = repoUrl(accessInfo) + "/pulls/" + number + "/reviews?per_page=100&page=" + page;
            String result = gitRequestProxy.get(url, exchangeHeaders(accessInfo));
            List<JsonNode> nodes = readArrayNodes(result);
            if (nodes.isEmpty()) {
                break;
            }
            for (JsonNode node : nodes) {
                GitPullRequestReview review = new GitPullRequestReview();
                review.setReviewer(text(node.path("user"), "login"));
                review.setState(normalizeReviewState(text(node, "state")));
                review.setSubmittedAt(parseTime(text(node, "submitted_at")));
                review.setBody(text(node, "body"));
                if (StringUtils.isNotBlank(review.getReviewer())) {
                    reviews.add(review);
                }
            }
            if (nodes.size() < 100) {
                break;
            }
        }
        return reviews;
    }

    @Override
    public void createTag(String tagName, String ref, GitAccessInfo accessInfo) {
        String existingUrl = repoUrl(accessInfo) + "/git/ref/tags/" + tagName;
        try (Response response = gitRequestProxy.getWithResponse(existingUrl, exchangeHeaders(accessInfo))) {
            if (response.isSuccessful()) {
                return;
            }
        }
        String sha = resolveCommitSha(ref, accessInfo);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ref", "refs/tags/" + tagName);
        body.put("sha", sha);
        String result = gitRequestProxy.post(repoUrl(accessInfo) + "/git/refs", ContractJson.write(body),
                exchangeHeaders(accessInfo));
        log.info("create github tag={} result={}", tagName, result);
    }

    @Override
    public String getRepositoryFullName(GitAccessInfo accessInfo) {
        return GitRepositoryIdentity.normalizeFullName(accessInfo.getOwner() + "/" + accessInfo.getGitServiceName());
    }

    private String resolveCommitSha(String ref, GitAccessInfo accessInfo) {
        if (StringUtils.isBlank(ref)) {
            throw new ApiException(ErrorCode.REQUEST_GIT_SERVER_FAILED);
        }
        if (ref.matches("[0-9a-fA-F]{40}")) {
            return ref;
        }
        String branchRef = ref.startsWith("refs/") ? ref : "heads/" + ref;
        String result = gitRequestProxy.get(repoUrl(accessInfo) + "/git/ref/" + branchRef,
                exchangeHeaders(accessInfo));
        JsonNode node = ContractJson.readTree(result);
        String sha = node == null ? null : text(node.path("object"), "sha");
        if (StringUtils.isBlank(sha)) {
            throw new ApiException(ErrorCode.REQUEST_GIT_SERVER_FAILED);
        }
        return sha;
    }

    private GitPullRequest parsePullRequest(JsonNode node, GitAccessInfo accessInfo) {
        if (Objects.isNull(node) || node.isMissingNode() || node.isNull()) {
            return null;
        }
        JsonNode head = node.path("head");
        JsonNode base = node.path("base");
        boolean merged = Boolean.TRUE.equals(boolValue(node, "merged"));
        String rawState = text(node, "state");
        GitPullRequest pullRequest = new GitPullRequest();
        pullRequest.setNumber(intValue(node, "number"));
        pullRequest.setTitle(text(node, "title"));
        pullRequest.setDescription(text(node, "body"));
        pullRequest.setSourceBranch(text(head, "ref"));
        pullRequest.setTargetBranch(text(base, "ref"));
        pullRequest.setRepoFullName(getRepositoryFullName(accessInfo));
        pullRequest.setAuthor(text(node.path("user"), "login"));
        pullRequest.setWebUrl(text(node, "html_url"));
        pullRequest.setState(normalizePrState(rawState, merged));
        pullRequest.setDraft(Boolean.TRUE.equals(boolValue(node, "draft")));
        pullRequest.setHeadSha(text(head, "sha"));
        pullRequest.setMergeCommitSha(text(node, "merge_commit_sha"));
        pullRequest.setMerged(merged);
        pullRequest.setMergedBy(text(node.path("merged_by"), "login"));
        pullRequest.setMergedTime(parseTime(text(node, "merged_at")));
        pullRequest.setClosedTime(parseTime(text(node, "closed_at")));
        pullRequest.setCreateTime(parseTime(text(node, "created_at")));
        pullRequest.setUpdateTime(parseTime(text(node, "updated_at")));
        return pullRequest;
    }

    private String repoUrl(GitAccessInfo accessInfo) {
        return accessInfo.getGitDomain() + String.format("/repos/%s/%s", accessInfo.getOwner(),
                accessInfo.getGitServiceName());
    }

    /**
     * 获取基础主干分支的sha
     */
    private String getBaseBranchSHA(GitAccessInfo accessInfo) {
        String url = repoUrl(accessInfo) + "/git/refs/heads/" + accessInfo.getMainBranch();
        String responseBody = gitRequestProxy.get(url, exchangeHeaders(accessInfo));
        log.info("get github sha result = {}", responseBody);
        JsonNode json = ContractJson.readTree(responseBody);
        String sha = json == null ? null : text(json.path("object"), "sha");
        if (StringUtils.isBlank(sha)) {
            throw new ApiException(ErrorCode.CREATE_BRANCH_ERROR);
        }
        return sha;
    }

    /**
     * 创建新的分支。
     */
    public boolean createBranch(String sha, String branch, GitAccessInfo gitAccessInfo) {
        String url = repoUrl(gitAccessInfo) + "/git/refs";
        log.info("request create branch url = {}", url);
        Map<String, Object> jsonBody = new LinkedHashMap<>();
        jsonBody.put("ref", "refs/heads/" + branch);
        jsonBody.put("sha", sha);
        String result = gitRequestProxy.post(url, ContractJson.write(jsonBody), exchangeHeaders(gitAccessInfo));
        log.info("create github branch result = {}", result);
        return true;
    }

    private static List<JsonNode> readArrayNodes(String json) {
        JsonNode node = ContractJson.readTree(json);
        if (node == null || !node.isArray()) {
            return Collections.emptyList();
        }
        List<JsonNode> nodes = new ArrayList<>();
        node.forEach(nodes::add);
        return nodes;
    }

    private static String text(JsonNode node, String field) {
        if (node == null) {
            return null;
        }
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() ? null : value.asText();
    }

    private static Integer intValue(JsonNode node, String field) {
        if (node == null) {
            return null;
        }
        JsonNode value = node.path(field);
        if (value.isMissingNode() || value.isNull()) {
            return null;
        }
        return value.isNumber() ? value.asInt() : null;
    }

    private static Boolean boolValue(JsonNode node, String field) {
        if (node == null) {
            return null;
        }
        JsonNode value = node.path(field);
        if (value.isMissingNode() || value.isNull()) {
            return null;
        }
        return value.asBoolean(false);
    }

    private static String normalizePrState(String rawState, boolean merged) {
        if (merged) {
            return GitPullRequest.STATE_MERGED;
        }
        String state = rawState == null ? "" : rawState.trim().toLowerCase(Locale.ROOT);
        if ("open".equals(state) || "opened".equals(state)) {
            return GitPullRequest.STATE_OPEN;
        }
        if ("closed".equals(state)) {
            return GitPullRequest.STATE_CLOSED;
        }
        if ("merged".equals(state)) {
            return GitPullRequest.STATE_MERGED;
        }
        return state.isEmpty() ? GitPullRequest.STATE_OPEN : state.toUpperCase(Locale.ROOT);
    }

    private static String normalizeReviewState(String rawState) {
        if (rawState == null) {
            return null;
        }
        String state = rawState.trim().toUpperCase(Locale.ROOT);
        if ("REQUEST_CHANGES".equals(state) || "REJECTED".equals(state)) {
            return GitPullRequestReview.STATE_CHANGES_REQUESTED;
        }
        if ("COMMENT".equals(state)) {
            return GitPullRequestReview.STATE_COMMENTED;
        }
        return state;
    }

    private static Long parseTime(String value) {
        if (StringUtils.isBlank(value)) {
            return null;
        }
        try {
            return OffsetDateTime.parse(value, DateTimeFormatter.ISO_OFFSET_DATE_TIME).toInstant().toEpochMilli();
        } catch (Exception ignored) {
            try {
                return Instant.parse(value).toEpochMilli();
            } catch (Exception ignoredAgain) {
                return null;
            }
        }
    }

    private static String encodeQuery(String value) {
        try {
            return URLEncoder.encode(value == null ? "" : value, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
