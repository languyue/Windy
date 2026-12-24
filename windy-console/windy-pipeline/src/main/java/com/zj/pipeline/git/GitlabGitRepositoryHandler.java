package com.zj.pipeline.git;

import com.fasterxml.jackson.databind.JsonNode;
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
import com.zj.pipeline.entity.vo.BranchInfo;
import com.zj.pipeline.entity.vo.GitlabRepositoryVo;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Response;
import org.apache.commons.collections4.CollectionUtils;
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

/**
 * @author guyuelan
 * @since 2023/7/3
 */
@Slf4j
@Component
public class GitlabGitRepositoryHandler implements IGitRepositoryHandler {
    private final GitRequestProxy gitRequestProxy;

    private Map<String, Integer> serviceIdMap = new HashMap<>();

    public GitlabGitRepositoryHandler(GitRequestProxy gitRequestProxy) {
        this.gitRequestProxy = gitRequestProxy;
    }

    private static Map<String, String> getTokenHeader(GitAccessInfo gitAccessInfo) {
        Map<String, String> header = new HashMap<>();
        String accessToken = gitAccessInfo.getAccessToken();
        header.put("Private-Token", accessToken);
        return header;
    }

    private void loadGitRepositories(GitAccessInfo accessInfo) {
        try {
            List<GitlabRepositoryVo> gitlabRepositories = getGitlabRepositories(accessInfo);
            serviceIdMap = gitlabRepositories.stream()
                    .collect(Collectors.toMap(this::getRepositoryName, GitlabRepositoryVo::getId,
                            (value1, value2) -> value2));
        } catch (Exception e) {
            log.info("load gitlab repositories error ={}", e.getMessage());
        }
    }

    /**
     * 如果仓库名称与git地址上名称不一致，则使用git地址上的名称
     */
    private String getRepositoryName(GitlabRepositoryVo repo) {
        String repositoryName = repo.getName().toLowerCase();
        if (!Objects.equals(repo.getName().toLowerCase(), repo.getPath().toLowerCase())) {
            repositoryName = repo.getPath().toLowerCase();
        }
        return repositoryName;
    }

    @Override
    public String gitType() {
        return GitType.Gitlab.name();
    }

    @Override
    public List<CommitMessage> getBranchCommits(String branch, GitAccessInfo accessInfo) {
        Integer projectId = transformProjectId(accessInfo);
        String path = String.format("/api/v4/projects/%s/repository/commits?ref_name=%s&per_page=%d", projectId,
                encodeQuery(branch), 20);
        String result = gitRequestProxy.get(accessInfo.getGitDomain() + path, getTokenHeader(accessInfo));
        JsonNode commitsJson = ContractJson.readTree(result);
        if (Objects.isNull(commitsJson) || !commitsJson.isArray()) {
            return Collections.emptyList();
        }
        List<CommitMessage> commits = new ArrayList<>();
        commitsJson.forEach(commitJson -> {
            CommitMessage commit = new CommitMessage();
            commit.setCommitId(text(commitJson, "id"));
            commit.setShortId(text(commitJson, "short_id"));
            commit.setMessage(text(commitJson, "message"));
            commit.setCommitUser(text(commitJson, "author_name"));
            commit.setCommitTime(convertIso8601ToTimestamp(text(commitJson, "created_at")));
            commits.add(commit);
        });
        return commits;
    }

    private String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() ? null : value.asText();
    }

    /**
     * 将 ISO 8601 格式的日期字符串转换为时间戳（毫秒）
     */
    public static long convertIso8601ToTimestamp(String iso8601Date) {
        OffsetDateTime dateTime = OffsetDateTime.parse(iso8601Date, DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        return dateTime.toInstant().toEpochMilli();
    }

    @Override
    public void createBranch(String branchName, GitAccessInfo accessInfo) {
        Integer projectId = requireProjectId(accessInfo);
        String path = String.format("/api/v4/projects/%s/repository/branches?branch=%s&ref=%s",
                projectId, encodeQuery(branchName), encodeQuery(accessInfo.getMainBranch()));
        String result = gitRequestProxy.post(accessInfo.getGitDomain() + path, "", getTokenHeader(accessInfo));
        log.info("gitlab create branch result = {}", result);
        BranchInfo branchInfo = ContractJson.read(result, BranchInfo.class);
        if (Objects.isNull(branchInfo) || !Objects.equals(branchInfo.getName(), branchName)) {
            throw new ApiException(ErrorCode.CREATE_BRANCH_ERROR);
        }
    }

    @Override
    public void deleteBranch(String branchName, GitAccessInfo accessInfo) {
        Integer projectId = requireProjectId(accessInfo);
        String path = String.format("/api/v4/projects/%s/repository/branches/%s", projectId,
                encodePathSegment(branchName));
        String result = gitRequestProxy.delete(accessInfo.getGitDomain() + path, getTokenHeader(accessInfo));
        log.info("gitlab delete branch result = {}", result);
    }

    @Override
    public List<String> listBranch(GitAccessInfo accessInfo) {
        Integer projectId = transformProjectId(accessInfo);
        if (Objects.isNull(projectId)) {
            log.info("can not get service project id={}", accessInfo.getGitServiceName());
            return Collections.emptyList();
        }

        String path = String.format("/api/v4/projects/%s/repository/branches?per_page=100", projectId);
        String result = gitRequestProxy.get(accessInfo.getGitDomain() + path, getTokenHeader(accessInfo));
        List<BranchInfo> branches = ContractJson.readList(result, BranchInfo.class);
        if (CollectionUtils.isEmpty(branches)) {
            log.info("can not get project branches ={}", projectId);
            return Collections.emptyList();
        }
        return branches.stream().map(BranchInfo::getName).collect(Collectors.toList());
    }

    private Integer transformProjectId(GitAccessInfo accessInfo) {
        Integer projectId = serviceIdMap.get(accessInfo.getGitServiceName().toLowerCase());
        if (Objects.isNull(projectId)) {
            loadGitRepositories(accessInfo);
        }
        projectId = serviceIdMap.get(accessInfo.getGitServiceName().toLowerCase());
        log.info("get service={} gitlab project id = {}", accessInfo.getGitServiceName(), projectId);
        return projectId;
    }

    private Integer requireProjectId(GitAccessInfo accessInfo) {
        Integer projectId = transformProjectId(accessInfo);
        if (Objects.isNull(projectId)) {
            throw new ApiException(ErrorCode.REQUEST_GIT_SERVER_FAILED);
        }
        return projectId;
    }

    @Override
    public void checkRepository(GitAccessInfo accessInfo) {
        List<GitlabRepositoryVo> repositories = getGitlabRepository(accessInfo);
        if (CollectionUtils.isEmpty(repositories)) {
            log.info("gitlab repository not exist={}", accessInfo.getGitServiceName());
            throw new ApiException(ErrorCode.REPO_NOT_EXIST);
        }

        Optional<GitlabRepositoryVo> optional = repositories.stream().filter(repo -> isMatchRepo(accessInfo, repo))
                .findAny();
        if (!optional.isPresent()) {
            log.info("user can not access gitlab repository permission={}", accessInfo.getGitServiceName());
            throw new ApiException(ErrorCode.USER_NO_PERMISSION);
        }

        boolean permission = optional.get().getPermissions().checkPermission();
        if (!permission) {
            log.info("user do not have gitlab repository permission={}", accessInfo.getGitServiceName());
            throw new ApiException(ErrorCode.GIT_NO_PERMISSION);
        }
    }

    private boolean isMatchRepo(GitAccessInfo accessInfo, GitlabRepositoryVo repo) {
        return Objects.equals(repo.getName().toLowerCase(), accessInfo.getGitServiceName().toLowerCase()) ||
                Objects.equals(repo.getPath().toLowerCase(), accessInfo.getGitServiceName().toLowerCase());
    }

    @Override
    public GitPullRequest createPullRequest(GitPullRequestCreate create, GitAccessInfo accessInfo) {
        Integer projectId = requireProjectId(accessInfo);
        Map<String, Object> body = new LinkedHashMap<>();
        String title = create.getTitle();
        if (Boolean.TRUE.equals(create.getDraft()) && StringUtils.isNotBlank(title)
                && !title.toLowerCase(Locale.ROOT).startsWith("draft:")) {
            title = "Draft: " + title;
        }
        body.put("title", title);
        body.put("description", Objects.toString(create.getDescription(), ""));
        body.put("source_branch", create.getSourceBranch());
        body.put("target_branch", create.getTargetBranch());
        String path = String.format("/api/v4/projects/%s/merge_requests", projectId);
        String result = gitRequestProxy.post(accessInfo.getGitDomain() + path, ContractJson.write(body),
                getTokenHeader(accessInfo));
        return parseMergeRequest(ContractJson.readTree(result), accessInfo);
    }

    @Override
    public GitPullRequest getPullRequest(Integer number, GitAccessInfo accessInfo) {
        Integer projectId = requireProjectId(accessInfo);
        String path = String.format("/api/v4/projects/%s/merge_requests/%s", projectId, number);
        String result = gitRequestProxy.get(accessInfo.getGitDomain() + path, getTokenHeader(accessInfo));
        return parseMergeRequest(ContractJson.readTree(result), accessInfo);
    }

    @Override
    public GitPullRequest findOpenPullRequest(String sourceBranch, GitAccessInfo accessInfo) {
        Integer projectId = requireProjectId(accessInfo);
        String path = String.format("/api/v4/projects/%s/merge_requests?state=opened&source_branch=%s&per_page=100",
                projectId, encodeQuery(sourceBranch));
        String result = gitRequestProxy.get(accessInfo.getGitDomain() + path, getTokenHeader(accessInfo));
        JsonNode nodes = ContractJson.readTree(result);
        if (Objects.isNull(nodes) || !nodes.isArray()) {
            return null;
        }
        for (JsonNode node : nodes) {
            if (Objects.equals(sourceBranch, text(node, "source_branch"))) {
                return parseMergeRequest(node, accessInfo);
            }
        }
        return null;
    }

    @Override
    public GitPullRequest closePullRequest(Integer number, GitAccessInfo accessInfo) {
        Integer projectId = requireProjectId(accessInfo);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("state_event", "close");
        String path = String.format("/api/v4/projects/%s/merge_requests/%s", projectId, number);
        String result = gitRequestProxy.put(accessInfo.getGitDomain() + path, ContractJson.write(body),
                getTokenHeader(accessInfo));
        return parseMergeRequest(ContractJson.readTree(result), accessInfo);
    }

    @Override
    public GitPullRequest mergePullRequest(Integer number, String commitTitle, String commitMessage,
            GitAccessInfo accessInfo) {
        Integer projectId = requireProjectId(accessInfo);
        Map<String, Object> body = new LinkedHashMap<>();
        if (StringUtils.isNotBlank(commitMessage)) {
            body.put("merge_commit_message", commitMessage);
        }
        String path = String.format("/api/v4/projects/%s/merge_requests/%s/merge", projectId, number);
        String result = gitRequestProxy.put(accessInfo.getGitDomain() + path, ContractJson.write(body),
                getTokenHeader(accessInfo));
        GitPullRequest pullRequest = parseMergeRequest(ContractJson.readTree(result), accessInfo);
        if (Objects.isNull(pullRequest)) {
            pullRequest = getPullRequest(number, accessInfo);
        }
        if (Objects.nonNull(pullRequest)) {
            pullRequest.setState(GitPullRequest.STATE_MERGED);
            pullRequest.setMerged(true);
        }
        return pullRequest;
    }

    @Override
    public List<GitPullRequestReview> listPullRequestReviews(Integer number, GitAccessInfo accessInfo) {
        Integer projectId = requireProjectId(accessInfo);
        String path = String.format("/api/v4/projects/%s/merge_requests/%s/approvals", projectId, number);
        try {
            String result = gitRequestProxy.get(accessInfo.getGitDomain() + path, getTokenHeader(accessInfo));
            JsonNode root = ContractJson.readTree(result);
            if (Objects.isNull(root) || Objects.isNull(root.get("approved_by")) || !root.get("approved_by").isArray()) {
                return Collections.emptyList();
            }
            List<GitPullRequestReview> reviews = new ArrayList<>();
            for (JsonNode approved : root.get("approved_by")) {
                String reviewer = text(approved.path("user"), "username");
                if (StringUtils.isBlank(reviewer)) {
                    reviewer = text(approved.path("user"), "name");
                }
                if (StringUtils.isBlank(reviewer)) {
                    continue;
                }
                GitPullRequestReview review = new GitPullRequestReview();
                review.setReviewer(reviewer);
                review.setState(GitPullRequestReview.STATE_APPROVED);
                reviews.add(review);
            }
            return reviews;
        } catch (Exception e) {
            log.info("query gitlab merge request approvals failed or unsupported, mr={} error={}", number,
                    e.getMessage());
            return Collections.emptyList();
        }
    }

    @Override
    public void createTag(String tagName, String ref, GitAccessInfo accessInfo) {
        Integer projectId = requireProjectId(accessInfo);
        String existingPath = String.format("/api/v4/projects/%s/repository/tags/%s", projectId,
                encodePathSegment(tagName));
        try (Response response = gitRequestProxy.getWithResponse(accessInfo.getGitDomain() + existingPath,
                getTokenHeader(accessInfo))) {
            if (response.isSuccessful()) {
                return;
            }
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tag_name", tagName);
        body.put("ref", ref);
        String path = String.format("/api/v4/projects/%s/repository/tags", projectId);
        String result = gitRequestProxy.post(accessInfo.getGitDomain() + path, ContractJson.write(body),
                getTokenHeader(accessInfo));
        log.info("create gitlab tag={} result={}", tagName, result);
    }

    @Override
    public String getRepositoryFullName(GitAccessInfo accessInfo) {
        String fullName = GitRepositoryIdentity.fullNameFromUrl(accessInfo.getGitUrl());
        if (StringUtils.isBlank(fullName)) {
            fullName = GitRepositoryIdentity.normalizeFullName(
                    accessInfo.getOwner() + "/" + accessInfo.getGitServiceName());
        }
        return fullName;
    }

    private GitPullRequest parseMergeRequest(JsonNode node, GitAccessInfo accessInfo) {
        if (Objects.isNull(node) || node.isMissingNode() || node.isNull()) {
            return null;
        }
        String rawState = text(node, "state");
        boolean merged = "merged".equalsIgnoreCase(rawState);
        GitPullRequest pullRequest = new GitPullRequest();
        pullRequest.setNumber(intValue(node, "iid"));
        pullRequest.setTitle(text(node, "title"));
        pullRequest.setDescription(text(node, "description"));
        pullRequest.setSourceBranch(text(node, "source_branch"));
        pullRequest.setTargetBranch(text(node, "target_branch"));
        pullRequest.setRepoFullName(getRepositoryFullName(accessInfo));
        pullRequest.setAuthor(text(node.path("author"), "username"));
        pullRequest.setWebUrl(text(node, "web_url"));
        pullRequest.setState(normalizePrState(rawState, merged));
        pullRequest.setDraft(Boolean.TRUE.equals(boolValue(node, "draft"))
                || Boolean.TRUE.equals(boolValue(node, "work_in_progress")));
        pullRequest.setHeadSha(firstNonBlank(text(node, "sha"), text(node.path("diff_refs"), "head_sha")));
        pullRequest.setMergeCommitSha(firstNonBlank(text(node, "merge_commit_sha"),
                text(node, "squash_commit_sha")));
        pullRequest.setMerged(merged);
        pullRequest.setMergedBy(text(node.path("merged_by"), "username"));
        pullRequest.setMergedTime(parseTime(text(node, "merged_at")));
        pullRequest.setClosedBy(text(node.path("closed_by"), "username"));
        pullRequest.setClosedTime(parseTime(text(node, "closed_at")));
        pullRequest.setCreateTime(parseTime(text(node, "created_at")));
        pullRequest.setUpdateTime(parseTime(text(node, "updated_at")));
        return pullRequest;
    }

    private static String normalizePrState(String rawState, boolean merged) {
        if (merged) {
            return GitPullRequest.STATE_MERGED;
        }
        String state = rawState == null ? "" : rawState.trim().toLowerCase(Locale.ROOT);
        if ("opened".equals(state) || "open".equals(state) || "locked".equals(state)) {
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

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (StringUtils.isNotBlank(value)) {
                return value;
            }
        }
        return null;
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

    private static String encodePathSegment(String value) {
        return encodeQuery(value);
    }

    private List<GitlabRepositoryVo> getGitlabRepositories(GitAccessInfo accessInfo) {
        Response response = gitRequestProxy.getWithResponse(accessInfo.getGitDomain() + "/api/v4/projects?per_page" +
                "=100&page=1", getTokenHeader(accessInfo));
        try {
            String result = response.body().string();
            List<GitlabRepositoryVo> allRepositories = ContractJson.readList(result, GitlabRepositoryVo.class);
            String pageNum = response.header("x-total-pages");
            allRepositories.addAll(requestAllRepositories(pageNum, accessInfo));
            return allRepositories;
        } catch (Exception e) {
            log.info("get gitlab repositories error", e);
            return Collections.emptyList();
        }
    }

    private List<GitlabRepositoryVo> requestAllRepositories(String numString, GitAccessInfo accessInfo) {
        if (StringUtils.isBlank(numString)) {
            log.info("gitlab response header not find x-total-pages");
            return Collections.emptyList();
        }

        int num = Integer.parseInt(numString);
        List<GitlabRepositoryVo> list = new ArrayList<>();
        for (int i = 2; i <= num; i++) {
            Response response = gitRequestProxy.getWithResponse(accessInfo.getGitDomain() + "/api/v4/projects" +
                            "?per_page=100&page=" + i,
                    getTokenHeader(accessInfo));
            try {
                String result = response.body().string();
                list.addAll(ContractJson.readList(result, GitlabRepositoryVo.class));
            } catch (Exception e) {
                log.info("get gitlab repositories error", e);
            }
        }
        return list;
    }

    private List<GitlabRepositoryVo> getGitlabRepository(GitAccessInfo accessInfo) {
        String result =
                gitRequestProxy.get(accessInfo.getGitDomain() + "/api/v4/projects?search=" + accessInfo.getGitServiceName(),
                        getTokenHeader(accessInfo));
        return ContractJson.readList(result, GitlabRepositoryVo.class);
    }
}
