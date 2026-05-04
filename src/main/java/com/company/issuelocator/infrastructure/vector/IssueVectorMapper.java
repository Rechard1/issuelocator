package com.company.issuelocator.infrastructure.vector;

import com.company.issuelocator.domain.entity.GitLabIssue;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * Issue 实体与向量 Document 的映射器
 */
@Component
public class IssueVectorMapper {

    /**
     * 将 Issue 实体转换为向量存储 Document
     */
    public Document toDocument(GitLabIssue issue) {
        String content = issue.toEmbeddingText();
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("issueId", issue.getIssueId());
        metadata.put("projectId", issue.getProjectId());
        metadata.put("projectPath", issue.getProjectPath());
        metadata.put("iid", issue.getIid());
        metadata.put("title", issue.getTitle());
        metadata.put("state", issue.getState());
        metadata.put("labels", issue.getLabels());
        metadata.put("author", issue.getAuthor());
        metadata.put("webUrl", issue.getWebUrl());
        metadata.put("embeddingVersion", issue.getEmbeddingVersion());

        return new Document(issue.getIssueId(), content, metadata);
    }

    /**
     * 从 Document metadata 中提取 Issue ID
     */
    public String extractIssueId(Document doc) {
        if (doc.getMetadata() != null && doc.getMetadata().get("issueId") != null) {
            return doc.getMetadata().get("issueId").toString();
        }
        return doc.getId();
    }
}
