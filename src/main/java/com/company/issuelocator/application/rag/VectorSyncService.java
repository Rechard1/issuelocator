package com.company.issuelocator.application.rag;

import com.company.issuelocator.domain.entity.GitLabIssue;
import com.company.issuelocator.domain.repository.GitLabIssueRepository;
import com.company.issuelocator.infrastructure.config.RagProperties;
import com.company.issuelocator.infrastructure.vector.IssueVectorMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 向量同步服务
 * <p>
 * 将未同步的 Issue 数据增量向量化，写入 pgvector。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VectorSyncService {

    private final GitLabIssueRepository issueRepository;
    private final VectorStore vectorStore;
    private final IssueVectorMapper vectorMapper;
    private final RagProperties ragProperties;

    /**
     * 定时任务：每 5 分钟检查一次未同步 Issue
     */
    @Scheduled(fixedDelay = 300_000) // 5 分钟
    public void scheduledSync() {
        try {
            syncUnsyncedIssues();
        } catch (Exception e) {
            log.error("定时向量同步失败", e);
        }
    }

    /**
     * 同步所有未同步的 Issue
     */
    @Async("embeddingExecutor")
    public void syncUnsyncedIssues() {
        List<GitLabIssue> unsynced = issueRepository.findBySyncedFalse();
        if (unsynced.isEmpty()) {
            return;
        }

        log.info("开始向量同步，共 {} 条 Issue", unsynced.size());

        // 分批处理，每批 50 条
        int batchSize = 50;
        for (int i = 0; i < unsynced.size(); i += batchSize) {
            List<GitLabIssue> batch = unsynced.subList(i, Math.min(i + batchSize, unsynced.size()));
            try {
                processBatch(batch);
            } catch (Exception e) {
                log.error("向量同步批次失败: i={}, size={}", i, batch.size(), e);
            }
        }

        log.info("向量同步完成");
    }

    /**
     * 同步指定项目的 Issue
     */
    @Async("embeddingExecutor")
    public void syncProjectIssues(String projectId) {
        List<GitLabIssue> issues = issueRepository.findByProjectId(projectId);
        issues = issues.stream()
                .filter(i -> !Boolean.TRUE.equals(i.getSynced()))
                .collect(Collectors.toList());

        if (issues.isEmpty()) {
            log.info("项目 {} 没有需要同步的 Issue", projectId);
            return;
        }

        log.info("开始同步项目 {} 的 {} 条 Issue", projectId, issues.size());
        processBatch(issues);
    }

    @Transactional
    protected void processBatch(List<GitLabIssue> issues) {
        try {
            // 1. 转换为 Document
            List<Document> documents = issues.stream()
                    .map(vectorMapper::toDocument)
                    .collect(Collectors.toList());

            // 2. 写入向量存储
            vectorStore.add(documents);

            // 3. 标记为已同步
            long version = System.currentTimeMillis();
            for (GitLabIssue issue : issues) {
                issueRepository.markSynced(issue.getIssueId(), version);
            }

            log.debug("向量同步批次完成: {} 条", issues.size());
        } catch (Exception e) {
            log.error("向量同步批次处理失败", e);
            throw e;
        }
    }
}
