package com.company.issuelocator.application.agent;

import lombok.Builder;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * Agent 查询响应 VO
 */
@Data
@Builder
public class AgentResponse {

    /** 用户原始查询 */
    private String query;

    /** AI 生成的回答 */
    private String answer;

    /** 推理过程说明 */
    private String reasoning;

    /** 相关 Issue 结果列表 */
    private List<IssueResult> results;

    /** 请求 ID（用于追踪） */
    private String requestId;

    /** 耗时（毫秒） */
    private long elapsedMs;

    /** 扩展信息 */
    private Map<String, Object> extra;

    @Data
    @Builder
    public static class IssueResult {
        private String issueId;
        private String title;
        private String state;
        private List<String> labels;
        private String url;
        private String author;
        private Double similarity;
        private String solution;
        private Double confidence;
    }
}
