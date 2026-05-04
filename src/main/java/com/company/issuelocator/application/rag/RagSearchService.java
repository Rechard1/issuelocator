package com.company.issuelocator.application.rag;

import com.company.issuelocator.domain.entity.GitLabIssue;
import com.company.issuelocator.domain.repository.GitLabIssueRepository;
import com.company.issuelocator.infrastructure.config.RagProperties;
import com.company.issuelocator.infrastructure.vector.IssueVectorMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.QuestionAnswerAdvisor;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * RAG 检索服务
 * <p>
 * 提供基于向量检索 + 数据库检索的混合检索能力。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RagSearchService {

    private final VectorStore vectorStore;
    private final IssueVectorMapper vectorMapper;
    private final GitLabIssueRepository issueRepository;
    private final RagProperties ragProperties;
    private final ChatClient chatClient;
    private final RedisTemplate<String, String> redisTemplate;

    private static final String RAG_CACHE_PREFIX = "rag:query:";

    /**
     * 向量检索：基于语义相似度检索相关 Issue
     */
    public List<Document> vectorSearch(String query, List<String> projectIds) {
        try {
            // 构建过滤条件
            String filterExpr = buildFilterExpression(projectIds);

            SearchRequest searchRequest = SearchRequest.builder()
                    .query(query)
                    .topK(ragProperties.getTopK())
                    .similarityThreshold(ragProperties.getSimilarityThreshold())
                    .filterExpression(filterExpr)
                    .build();

            List<Document> results = vectorStore.similaritySearch(searchRequest);
            log.debug("向量检索返回 {} 条结果", results.size());
            return results;
        } catch (Exception e) {
            log.error("向量检索失败: {}", e.getMessage(), e);
            return List.of();
        }
    }

    /**
     * 全文检索：基于关键词的数据库检索
     */
    public List<GitLabIssue> fulltextSearch(String query, List<String> projectIds, int limit) {
        try {
            if (projectIds == null || projectIds.isEmpty()) {
                return issueRepository.searchByKeywordGlobal(query, limit);
            }

            List<GitLabIssue> results = new java.util.ArrayList<>();
            for (String projectId : projectIds) {
                results.addAll(issueRepository.searchByKeyword(projectId, query, limit));
            }
            return results.stream()
                    .distinct()
                    .limit(limit)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            log.error("全文检索失败: {}", e.getMessage(), e);
            return List.of();
        }
    }

    /**
     * 混合检索：向量检索 + 全文检索，合并去重
     */
    public HybridSearchResult hybridSearch(String query, List<String> projectIds) {
        // 1. 检查缓存
        String cacheKey = RAG_CACHE_PREFIX + query.hashCode();
        String cached = redisTemplate.opsForValue().get(cacheKey);
        if (cached != null) {
            log.debug("命中 RAG 缓存");
        }

        // 2. 向量检索
        List<Document> vectorResults = vectorSearch(query, projectIds);

        // 3. 全文检索
        List<GitLabIssue> textResults = fulltextSearch(query, projectIds, ragProperties.getTopK());

        // 4. 合并结果（从向量结果获取 Issue 详情）
        List<IssueSearchResult> mergedResults = new java.util.ArrayList<>();
        java.util.Set<String> seenIds = new java.util.HashSet<>();

        // 优先加入向量检索结果（语义更准）
        for (Document doc : vectorResults) {
            String issueId = vectorMapper.extractIssueId(doc);
            if (seenIds.add(issueId)) {
                issueRepository.findById(issueId).ifPresent(issue -> {
                    double score = doc.getMetadata() != null && doc.getMetadata().get("distance") != null
                            ? Double.parseDouble(doc.getMetadata().get("distance").toString())
                            : 0.0;
                    mergedResults.add(new IssueSearchResult(issue, score, "vector"));
                });
            }
        }

        // 补充全文检索结果
        for (GitLabIssue issue : textResults) {
            if (seenIds.add(issue.getIssueId())) {
                mergedResults.add(new IssueSearchResult(issue, 0.5, "fulltext"));
            }
        }

        // 限制返回数量
        List<IssueSearchResult> finalResults = mergedResults.stream()
                .limit(ragProperties.getRerankTopN())
                .collect(Collectors.toList());

        // 写入缓存（5 分钟）
        try {
            redisTemplate.opsForValue().set(cacheKey, "1", 5, TimeUnit.MINUTES);
        } catch (Exception ignored) {
        }

        return new HybridSearchResult(finalResults, vectorResults.size(), textResults.size());
    }

    /**
     * 使用 QuestionAnswerAdvisor 进行 RAG 问答
     */
    public String answerWithRag(String userQuery, List<String> projectIds) {
        String filterExpr = buildFilterExpression(projectIds);

        SearchRequest searchRequest = SearchRequest.builder()
                .query(userQuery)
                .topK(ragProperties.getTopK())
                .similarityThreshold(ragProperties.getSimilarityThreshold())
                .filterExpression(filterExpr)
                .build();

        return chatClient.prompt()
                .user(userQuery)
                .advisors(new QuestionAnswerAdvisor(vectorStore, searchRequest))
                .call()
                .content();
    }

    /**
     * 使用 QuestionAnswerAdvisor 进行流式 RAG 问答
     */
    public org.reactivestreams.Publisher<ChatResponse> streamAnswerWithRag(String userQuery, List<String> projectIds) {
        String filterExpr = buildFilterExpression(projectIds);

        SearchRequest searchRequest = SearchRequest.builder()
                .query(userQuery)
                .topK(ragProperties.getTopK())
                .similarityThreshold(ragProperties.getSimilarityThreshold())
                .filterExpression(filterExpr)
                .build();

        return chatClient.prompt()
                .user(userQuery)
                .advisors(new QuestionAnswerAdvisor(vectorStore, searchRequest))
                .stream()
                .chatResponse();
    }

    /**
     * 构建过滤表达式
     */
    private String buildFilterExpression(List<String> projectIds) {
        if (projectIds == null || projectIds.isEmpty()) {
            return "";
        }
        // 生成类似 SQL 的过滤表达式: projectId IN ('p1', 'p2')
        String ids = projectIds.stream()
                .map(id -> "'" + id + "'")
                .collect(Collectors.joining(", "));
        return "projectId IN (" + ids + ")";
    }

    /**
     * 检索结果记录
     */
    public record IssueSearchResult(GitLabIssue issue, double score, String source) {
    }

    /**
     * 混合检索结果
     */
    public record HybridSearchResult(
            List<IssueSearchResult> results,
            int vectorCount,
            int fulltextCount
    ) {
    }
}
