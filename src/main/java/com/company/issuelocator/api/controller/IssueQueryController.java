package com.company.issuelocator.api.controller;

import com.company.issuelocator.api.dto.IssueQueryRequest;
import com.company.issuelocator.api.dto.IssueQueryResponse;
import com.company.issuelocator.api.dto.SyncRequest;
import com.company.issuelocator.application.agent.AgentResponse;
import com.company.issuelocator.application.agent.IssueAgentService;
import com.company.issuelocator.application.gitlab.IssueSyncService;
import com.company.issuelocator.application.rag.RagSearchService;
import com.company.issuelocator.domain.entity.GitLabIssue;
import com.company.issuelocator.domain.entity.SyncTask;
import com.company.issuelocator.domain.repository.GitLabIssueRepository;
import com.company.issuelocator.domain.repository.SyncTaskRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Issue 查询 API 控制器
 */
@Slf4j
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class IssueQueryController {

    private final IssueAgentService agentService;
    private final IssueSyncService syncService;
    private final RagSearchService ragSearchService;
    private final GitLabIssueRepository issueRepository;
    private final SyncTaskRepository syncTaskRepository;

    /**
     * 智能查询入口（非流式）
     */
    @PostMapping("/query")
    public ResponseEntity<IssueQueryResponse> query(@Valid @RequestBody IssueQueryRequest request) {
        String requestId = generateRequestId();
        long start = System.currentTimeMillis();

        AgentResponse agentResponse = agentService.query(
                request.getQuery(),
                request.getProjectIds(),
                request.getFilters() != null ?
                        new java.util.HashMap<>() {{ put("state", request.getFilters().getState()); }} :
                        new java.util.HashMap<>()
        );

        IssueQueryResponse response = IssueQueryResponse.builder()
                .requestId(requestId)
                .query(request.getQuery())
                .answer(agentResponse.getAnswer())
                .reasoning(agentResponse.getReasoning())
                .results(mapResults(agentResponse.getResults()))
                .elapsedMs(System.currentTimeMillis() - start)
                .build();

        return ResponseEntity.ok(response);
    }

    /**
     * 智能查询入口（流式 SSE）
     */
    @PostMapping(value = "/query/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamQuery(@Valid @RequestBody IssueQueryRequest request) {
        SseEmitter emitter = new SseEmitter(120_000L);

        try {
            org.reactivestreams.Publisher<ChatResponse> stream = agentService.streamQuery(
                    request.getQuery(),
                    request.getProjectIds()
            );

            // 使用 Reactor 订阅并转发到 SSE
            reactor.core.publisher.Flux.from(stream)
                    .subscribe(
                            chunk -> {
                                try {
                                    String content = chunk.getResult().getOutput().getText();
                                    emitter.send(SseEmitter.event()
                                            .name("message")
                                            .data(content));
                                } catch (IOException e) {
                                    emitter.completeWithError(e);
                                }
                            },
                            emitter::completeWithError,
                            emitter::complete
                    );
        } catch (Exception e) {
            emitter.completeWithError(e);
        }

        return emitter;
    }

    /**
     * 直接向量检索（调试用）
     */
    @GetMapping("/search")
    public ResponseEntity<List<IssueQueryResponse.IssueResult>> search(
            @RequestParam String q,
            @RequestParam(required = false) List<String> projectIds,
            @RequestParam(defaultValue = "5") int limit) {

        RagSearchService.HybridSearchResult result = ragSearchService.hybridSearch(q, projectIds);

        List<IssueQueryResponse.IssueResult> results = result.results().stream()
                .map(r -> IssueQueryResponse.IssueResult.builder()
                        .issueId(r.issue().getIssueId())
                        .projectPath(r.issue().getProjectPath())
                        .iid(r.issue().getIid())
                        .title(r.issue().getTitle())
                        .state(r.issue().getState())
                        .labels(r.issue().getLabels())
                        .url(r.issue().getWebUrl())
                        .author(r.issue().getAuthor())
                        .similarity(r.score())
                        .createdAt(r.issue().getCreatedAt())
                        .updatedAt(r.issue().getUpdatedAt())
                        .build())
                .limit(limit)
                .collect(Collectors.toList());

        return ResponseEntity.ok(results);
    }

    /**
     * 获取单个 Issue 详情
     */
    @GetMapping("/issues/{issueId}")
    public ResponseEntity<GitLabIssue> getIssue(@PathVariable String issueId) {
        return issueRepository.findById(issueId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * 触发同步任务
     */
    @PostMapping("/sync")
    public ResponseEntity<SyncResponse> sync(@Valid @RequestBody SyncRequest request) {
        String projectPath = request.getProjectPath();
        String syncType = request.getSyncType();

        if ("FULL".equalsIgnoreCase(syncType)) {
            if (projectPath == null || projectPath.isEmpty()) {
                return ResponseEntity.badRequest().body(new SyncResponse("FAILED", "全量同步必须指定 projectPath"));
            }
            syncService.fullSync(projectPath);
        } else {
            if (projectPath == null || projectPath.isEmpty()) {
                // 增量同步所有项目
                List<String> projectIds = issueRepository.findAllProjectIds();
                for (String pid : projectIds.stream().distinct().limit(10).toList()) {
                    syncService.incrementalSync(pid);
                }
            } else {
                syncService.incrementalSync(projectPath);
            }
        }

        return ResponseEntity.accepted()
                .body(new SyncResponse("ACCEPTED", "同步任务已提交，请通过 /api/v1/sync/tasks 查询进度"));
    }

    /**
     * 查询同步任务列表
     */
    @GetMapping("/sync/tasks")
    public ResponseEntity<List<SyncTask>> listSyncTasks() {
        return ResponseEntity.ok(syncTaskRepository.findTop10ByOrderByDbCreatedAtDesc());
    }

    /**
     * 获取统计信息
     */
    @GetMapping("/stats")
    public ResponseEntity<StatsResponse> getStats() {
        long totalIssues = issueRepository.count();
        long syncedIssues = issueRepository.countSynced();
        List<String> projectIds = issueRepository.findAllProjectIds();

        return ResponseEntity.ok(StatsResponse.builder()
                .totalIssues(totalIssues)
                .syncedIssues(syncedIssues)
                .projectCount(projectIds.size())
                .projects(projectIds)
                .build());
    }

    // ==================== 辅助方法 ====================

    private List<IssueQueryResponse.IssueResult> mapResults(List<AgentResponse.IssueResult> results) {
        if (results == null) return List.of();
        return results.stream()
                .map(r -> IssueQueryResponse.IssueResult.builder()
                        .issueId(r.getIssueId())
                        .title(r.getTitle())
                        .state(r.getState())
                        .labels(r.getLabels())
                        .url(r.getUrl())
                        .author(r.getAuthor())
                        .similarity(r.getSimilarity())
                        .solution(r.getSolution())
                        .confidence(r.getConfidence())
                        .build())
                .collect(Collectors.toList());
    }

    private String generateRequestId() {
        return "req_" + LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
                + "_" + UUID.randomUUID().toString().substring(0, 6);
    }

    // ==================== 内部响应类 ====================

    @lombok.Data
    @lombok.AllArgsConstructor
    public static class SyncResponse {
        private String status;
        private String message;
    }

    @lombok.Data
    @lombok.Builder
    public static class StatsResponse {
        private long totalIssues;
        private long syncedIssues;
        private int projectCount;
        private List<String> projects;
    }
}
