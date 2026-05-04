package com.company.issuelocator.infrastructure.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * RAG 配置属性
 */
@Data
@Component
@ConfigurationProperties(prefix = "rag")
public class RagProperties {

    /** 相似度阈值 */
    private double similarityThreshold = 0.6;

    /** 检索 Top-K */
    private int topK = 10;

    /** Re-rank 后的 Top-N */
    private int rerankTopN = 5;

    /** 最大上下文 Token 数 */
    private int maxContextTokens = 8000;

    /** 查询扩展是否启用 */
    private boolean queryExpansionEnabled = true;

    /** 查询扩展数量 */
    private int queryExpansionCount = 3;
}
