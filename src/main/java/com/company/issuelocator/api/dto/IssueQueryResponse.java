package com.company.issuelocator.api.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Issue 查询响应 DTO
 */
@Data
@Builder
public class IssueQueryResponse {

    private String requestId;
    private String query;
    private String answer;
    private String reasoning;
    private List<IssueResult> results;
    private long elapsedMs;
    private Map<String, Object> extra;

    @Data
    @Builder
    public static class IssueResult {
        private String issueId;
        private String projectPath;
        private Integer iid;
        private String title;
        private String state;
        private List<String> labels;
        private String url;
        private String author;
        private String assignee;
        private Double similarity;
        private String solution;
        private Double confidence;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }
}
