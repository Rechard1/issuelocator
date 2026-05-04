package com.company.issuelocator.application.gitlab;

import com.company.issuelocator.domain.entity.GitLabIssue;
import com.company.issuelocator.domain.entity.IssueComment;
import com.company.issuelocator.domain.entity.SyncTask;
import com.company.issuelocator.domain.repository.GitLabIssueRepository;
import com.company.issuelocator.domain.repository.IssueCommentRepository;
import com.company.issuelocator.domain.repository.SyncTaskRepository;
import com.company.issuelocator.infrastructure.config.GitLabProperties;
import com.company.issuelocator.infrastructure.gitlab.GitLabApiClient;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

/**
 * Issue 同步服务
 * <p>
 * 负责将 GitLab Issue 数据同步到本地数据库，支持全量同步和增量同步。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IssueSyncService {

    private final GitLabApiClient gitLabApiClient;
    private final GitLabIssueRepository issueRepository;
    private final IssueCommentRepository commentRepository;
    private final SyncTaskRepository syncTaskRepository;
    private final GitLabProperties gitLabProperties;

    private static final DateTimeFormatter GITLAB_DATE_FORMATTER =
            DateTimeFormatter.ISO_DATE_TIME;

    /**
     * 执行全量同步（指定项目）
     */
    @Async("syncTaskExecutor")
    public CompletableFuture<SyncTask> fullSync(String projectPath) {
        SyncTask task = createTask("FULL", projectPath);
        try {
            task.setStartedAt(LocalDateTime.now());
            task.setStatus("RUNNING");
            syncTaskRepository.save(task);

            List<JsonNode> issues = gitLabApiClient.fetchAllIssues(
                    projectPath,
                    "all",
                    gitLabProperties.getSync().getMaxIssuesPerProject()
            );

            int count = saveIssues(issues, projectPath);
            task.setIssueCount(count);
            task.setStatus("SUCCESS");
            task.setFinishedAt(LocalDateTime.now());
            log.info("项目 {} 全量同步完成，共 {} 条 Issue", projectPath, count);
        } catch (Exception e) {
            log.error("项目 {} 全量同步失败", projectPath, e);
            task.setStatus("FAILED");
            task.setErrorMsg(e.getMessage());
            task.setFinishedAt(LocalDateTime.now());
        }
        syncTaskRepository.save(task);
        return CompletableFuture.completedFuture(task);
    }

    /**
     * 执行增量同步（指定项目）
     * <p>
     * 同步最近更新过的 Issue。
     */
    @Async("syncTaskExecutor")
    public CompletableFuture<SyncTask> incrementalSync(String projectPath) {
        SyncTask task = createTask("INCREMENTAL", projectPath);
        try {
            task.setStartedAt(LocalDateTime.now());
            task.setStatus("RUNNING");
            syncTaskRepository.save(task);

            // 拉取最近更新的 opened/closed Issue
            List<JsonNode> openedIssues = gitLabApiClient.fetchAllIssues(
                    projectPath, "opened", gitLabProperties.getSync().getMaxIssuesPerProject()
            );
            List<JsonNode> closedIssues = gitLabApiClient.fetchAllIssues(
                    projectPath, "closed", gitLabProperties.getSync().getMaxIssuesPerProject()
            );

            List<JsonNode> allIssues = new ArrayList<>();
            allIssues.addAll(openedIssues);
            allIssues.addAll(closedIssues);

            int count = saveIssues(allIssues, projectPath);
            task.setIssueCount(count);
            task.setStatus("SUCCESS");
            task.setFinishedAt(LocalDateTime.now());
            log.info("项目 {} 增量同步完成，共 {} 条 Issue", projectPath, count);
        } catch (Exception e) {
            log.error("项目 {} 增量同步失败", projectPath, e);
            task.setStatus("FAILED");
            task.setErrorMsg(e.getMessage());
            task.setFinishedAt(LocalDateTime.now());
        }
        syncTaskRepository.save(task);
        return CompletableFuture.completedFuture(task);
    }

    /**
     * 批量保存 Issue
     */
    @Transactional
    public int saveIssues(List<JsonNode> issueNodes, String projectPath) {
        int count = 0;
        for (JsonNode node : issueNodes) {
            try {
                GitLabIssue issue = parseIssue(node, projectPath);
                if (issue != null) {
                    Optional<GitLabIssue> existing = issueRepository.findById(issue.getIssueId());
                    if (existing.isPresent()) {
                        // 更新已有记录
                        GitLabIssue old = existing.get();
                        if (isIssueChanged(old, issue)) {
                            issue.setSynced(false);
                            issue.setEmbeddingVersion(old.getEmbeddingVersion() + 1);
                        } else {
                            issue.setSynced(old.getSynced());
                            issue.setEmbeddingVersion(old.getEmbeddingVersion());
                        }
                        issueRepository.save(issue);
                    } else {
                        issue.setSynced(false);
                        issue.setEmbeddingVersion(0L);
                        issueRepository.save(issue);
                        count++;
                    }

                    // 同步评论
                    syncIssueComments(issue);
                }
            } catch (Exception e) {
                log.warn("解析 Issue 失败: {}", node.path("iid").asText(), e);
            }
        }
        return count;
    }

    /**
     * 同步 Issue 评论
     */
    @Transactional
    public void syncIssueComments(GitLabIssue issue) {
        try {
            List<JsonNode> notes = gitLabApiClient.listIssueNotes(issue.getProjectId(), issue.getIid());
            // 删除旧评论
            commentRepository.deleteByIssueId(issue.getIssueId());

            List<IssueComment> comments = notes.stream()
                    .map(this::parseComment)
                    .filter(c -> c != null)
                    .peek(c -> c.setIssueId(issue.getIssueId()))
                    .collect(Collectors.toList());
            commentRepository.saveAll(comments);
        } catch (Exception e) {
            log.warn("同步评论失败: issueId={}", issue.getIssueId(), e);
        }
    }

    /**
     * 判断 Issue 是否有变更
     */
    private boolean isIssueChanged(GitLabIssue old, GitLabIssue neo) {
        return !old.getTitle().equals(neo.getTitle())
                || !old.getState().equals(neo.getState())
                || (old.getDescription() == null ? neo.getDescription() != null
                : !old.getDescription().equals(neo.getDescription()));
    }

    private GitLabIssue parseIssue(JsonNode node, String projectPath) {
        try {
            String projectId = node.path("project_id").asText();
            Integer iid = node.path("iid").asInt();
            String issueId = projectId + "#" + iid;

            GitLabIssue issue = new GitLabIssue();
            issue.setIssueId(issueId);
            issue.setProjectId(projectId);
            issue.setProjectPath(projectPath);
            issue.setIid(iid);
            issue.setTitle(node.path("title").asText(""));
            issue.setDescription(node.path("description").asText(null));
            issue.setState(node.path("state").asText(""));
            issue.setWebUrl(node.path("web_url").asText(""));
            issue.setAuthor(node.path("author").path("username").asText(""));
            issue.setAssignee(node.path("assignee").path("username").asText(null));
            issue.setMilestone(node.path("milestone").path("title").asText(null));
            issue.setCreatedAt(parseDateTime(node.path("created_at").asText(null)));
            issue.setUpdatedAt(parseDateTime(node.path("updated_at").asText(null)));
            issue.setClosedAt(parseDateTime(node.path("closed_at").asText(null)));

            // 解析标签
            JsonNode labelsNode = node.path("labels");
            if (labelsNode.isArray()) {
                List<String> labels = StreamSupport.stream(labelsNode.spliterator(), false)
                        .map(JsonNode::asText)
                        .collect(Collectors.toList());
                issue.setLabels(labels);
            }

            return issue;
        } catch (Exception e) {
            log.warn("解析 Issue JSON 失败", e);
            return null;
        }
    }

    private IssueComment parseComment(JsonNode node) {
        try {
            return IssueComment.builder()
                    .gitlabNoteId(node.path("id").asLong())
                    .body(node.path("body").asText(""))
                    .author(node.path("author").path("username").asText(""))
                    .system(node.path("system").asBoolean(false))
                    .createdAt(parseDateTime(node.path("created_at").asText(null)))
                    .build();
        } catch (Exception e) {
            return null;
        }
    }

    private LocalDateTime parseDateTime(String dateStr) {
        if (dateStr == null || dateStr.isEmpty()) {
            return null;
        }
        try {
            return LocalDateTime.parse(dateStr, GITLAB_DATE_FORMATTER);
        } catch (Exception e) {
            return null;
        }
    }

    private SyncTask createTask(String type, String projectPath) {
        return SyncTask.builder()
                .taskType(type)
                .projectPath(projectPath)
                .status("PENDING")
                .issueCount(0)
                .build();
    }
}
