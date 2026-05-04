package com.company.issuelocator.infrastructure.config;

import com.company.issuelocator.infrastructure.vector.IssueVectorMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * AI 基础设施配置类
 * <p>
 * 配置向量存储、Embedding 模型等 Spring AI 核心组件。
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class AiInfrastructureConfig {

    private final JdbcTemplate jdbcTemplate;
    private final EmbeddingModel embeddingModel;

    /**
     * pgvector 向量存储 Bean
     * <p>
     * 使用 Spring AI 提供的 PgVectorStore，自动管理 Issue 向量的增删改查。
     * 表结构由 spring.ai.vectorstore.pgvector.initialize-schema=true 自动初始化。
     */
    @Bean
    public VectorStore vectorStore() {
        return new PgVectorStore(jdbcTemplate, embeddingModel,
                PgVectorStore.PgVectorStoreConfig.builder()
                        .dimensions(768)
                        .distanceType(PgVectorStore.PgDistanceType.COSINE_DISTANCE)
                        .initializeSchema(true)
                        .schemaName("public")
                        .vectorTableName("issue_embeddings")
                        .removeExistingVectorStoreTable(false)
                        .build());
    }

    /**
     * Issue 向量映射器
     */
    @Bean
    public IssueVectorMapper issueVectorMapper() {
        return new IssueVectorMapper();
    }
}
