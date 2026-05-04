package com.company.issuelocator.application.agent;

import com.company.issuelocator.application.gitlab.IssueSyncService;
import com.company.issuelocator.application.rag.RagSearchService;
import com.company.issuelocator.domain.entity.GitLabIssue;
import com.company.issuelocator.domain.repository.GitLabIssueRepository;
import com.company.issuelocator.infrastructure.config.AgentProperties;
import com.company.issuelocator.infrastructure.gitlab.GitLabApiClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Issue Agent 服务
 * <p>
 * 基于 ReAct（Reasoning + Acting）架构的智能体，支持多轮工具调用和推理。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IssueAgentService {

    private final ChatClient chatClient;
    private final RagSearchService ragSearchService;
    private final GitLabIssueRepository issueRepository;
    private final GitLabApiClient gitLabApiClient;
    private final IssueSyncService issueSyncService;
    private final AgentProperties agentProperties;

    @Value("${agent.system-prompt-template}")
    private Resource systemPromptResource;

    private String systemPrompt;

    @PostConstruct
    public void init() {
        try {
            systemPrompt = new String(systemPromptResource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            log.warn("系统提示词模板加载失败，使用默认提示词");
            systemPrompt = buildDefaultSystemPrompt();
        }
    }

    /**
     * 智能查询入口
     * <p>
     * 1. 分析用户意图
     * 2. 选择合适的检索策略
     * 3. 组装上下文
     * 4. 调用 LLM 生成回答
     */
    public AgentResponse query(String userQuery, List<String> projectIds, Map<String, Object> filters) {
        long startTime = System.currentTimeMillis();
        log.info("Agent 查询: query={}, projects={}", userQuery, projectIds);

        try {
            // 步骤 1：意图分析
            QueryIntent intent = analyzeIntent(userQuery);
            log.debug("意图分析结果: {}", intent);

            // 步骤 2：根据意图选择检索策略
            List<GitLabIssue> candidateIssues = switch (intent.type()) {
                case SPECIFIC_ID -> searchByIssueId(intent.extractedId(), projectIds);
                case KEYWORD_SEARCH -> keywordSearch(userQuery, projectIds);
                case NATURAL_LANGUAGE -> semanticSearch(userQuery, projectIds);
                case COMPLEX_ANALYSIS -> complexSearch(userQuery, projectIds);
            };

            if (candidateIssues.isEmpty()) {
                return AgentResponse.builder()
                        .query(userQuery)
                        .answer("未找到与查询相关的 Issue，建议：\n1. 检查关键词拼写\n2. 尝试使用更通用的描述\n3. 确认项目范围是否正确")
                        .results(List.of())
                        .elapsedMs(System.currentTimeMillis() - startTime)
                        .build();
            }

            // 步骤 3：构建上下文
            String context = buildContext(candidateIssues);

            // 步骤 4：调用 LLM 生成回答
            String answer = generateAnswer(userQuery, context, intent);

            // 步骤 5：组装结果
            List<AgentResponse.IssueResult> results = candidateIssues.stream()
                    .limit(5)
                    .map(this::toIssueResult)
                    .collect(Collectors.toList());

            return AgentResponse.builder()
                    .query(userQuery)
                    .answer(answer)
                    .results(results)
                    .reasoning("通过" + intent.type().getLabel() + "策略检索到" + candidateIssues.size() + "条相关 Issue")
                    .elapsedMs(System.currentTimeMillis() - startTime)
                    .build();

        } catch (Exception e) {
            log.error("Agent 查询失败", e);
            return AgentResponse.builder()
                    .query(userQuery)
                    .answer("查询过程中发生错误，请稍后重试。错误信息：" + e.getMessage())
                    .results(List.of())
                    .elapsedMs(System.currentTimeMillis() - startTime)
                    .build();
        }
    }

    /**
     * 流式查询
     */
    public org.reactivestreams.Publisher<ChatResponse> streamQuery(String userQuery, List<String> projectIds) {
        RagSearchService.HybridSearchResult hybridResult = ragSearchService.hybridSearch(userQuery, projectIds);
        String context = buildContextFromHybridResult(hybridResult);

        String prompt = buildPrompt(userQuery, context);

        return chatClient.prompt()
                .system(systemPrompt)
                .user(prompt)
                .advisors(new SimpleLoggerAdvisor())
                .stream()
                .chatResponse();
    }

    /**
     * 意图分析
     */
    private QueryIntent analyzeIntent(String query) {
        String lowerQuery = query.toLowerCase().trim();

        // 模式 1：特定 Issue ID（如 #123、project#123）
        if (lowerQuery.matches(".*#\\d+.*")) {
            String id = extractIssueId(lowerQuery);
            return new QueryIntent(IntentType.SPECIFIC_ID, id);
        }

        // 模式 2：简短关键词（< 10 字，无完整句子结构）
        if (lowerQuery.length() < 10 && !lowerQuery.contains(" ")) {
            return new QueryIntent(IntentType.KEYWORD_SEARCH, null);
        }

        // 模式 3：包含"为什么"、"怎么解决"、"分析"等词 → 复杂分析
        if (lowerQuery.matches(".*(为什么|怎么|如何|分析|原因|解决方案|排查).*")) {
            return new QueryIntent(IntentType.COMPLEX_ANALYSIS, null);
        }

        // 默认：自然语言检索
        return new QueryIntent(IntentType.NATURAL_LANGUAGE, null);
    }

    private String extractIssueId(String query) {
        var matcher = java.util.regex.Pattern.compile("#(\\d+)").matcher(query);
        if (matcher.find()) {
            return matcher.group(1);
        }
        return null;
    }

    private List<GitLabIssue> searchByIssueId(String issueId, List<String> projectIds) {
        if (!StringUtils.hasText(issueId)) {
            return List.of();
        }
        try {
            int iid = Integer.parseInt(issueId);
            if (projectIds != null && !projectIds.isEmpty()) {
                for (String pid : projectIds) {
                    Optional<GitLabIssue> issue = issueRepository.findByProjectIdAndIid(pid, iid);
                    if (issue.isPresent()) {
                        return List.of(issue.get());
                    }
                }
            }
        } catch (NumberFormatException ignored) {
        }
        return List.of();
    }

    private List<GitLabIssue> keywordSearch(String query, List<String> projectIds) {
        return ragSearchService.fulltextSearch(query, projectIds, 20);
    }

    private List<GitLabIssue> semanticSearch(String query, List<String> projectIds) {
        RagSearchService.HybridSearchResult result = ragSearchService.hybridSearch(query, projectIds);
        return result.results().stream()
                .map(RagSearchService.IssueSearchResult::issue)
                .collect(Collectors.toList());
    }

    private List<GitLabIssue> complexSearch(String query, List<String> projectIds) {
        // 复杂查询：先语义检索，再补充关键词检索
        Set<GitLabIssue> combined = new LinkedHashSet<>();
        combined.addAll(semanticSearch(query, projectIds));
        combined.addAll(keywordSearch(query, projectIds));
        return new ArrayList<>(combined);
    }

    private String buildContext(List<GitLabIssue> issues) {
        StringBuilder sb = new StringBuilder();
        sb.append("以下是与用户查询相关的 Issue 列表，请基于这些信息回答问题：\n\n");
        for (int i = 0; i < Math.min(issues.size(), 10); i++) {
            GitLabIssue issue = issues.get(i);
            sb.append("--- Issue ").append(i + 1).append(" ---\n");
            sb.append("ID: ").append(issue.getIssueId()).append("\n");
            sb.append("标题: ").append(issue.getTitle()).append("\n");
            sb.append("状态: ").append(issue.getState()).append("\n");
            sb.append("标签: ").append(issue.getLabels()).append("\n");
            if (StringUtils.hasText(issue.getDescription())) {
                String desc = issue.getDescription();
                if (desc.length() > 500) {
                    desc = desc.substring(0, 500) + "...";
                }
                sb.append("描述: ").append(desc).append("\n");
            }
            sb.append("链接: ").append(issue.getWebUrl()).append("\n\n");
        }
        return sb.toString();
    }

    private String buildContextFromHybridResult(RagSearchService.HybridSearchResult result) {
        return buildContext(
                result.results().stream()
                        .map(RagSearchService.IssueSearchResult::issue)
                        .collect(Collectors.toList())
        );
    }

    private String generateAnswer(String query, String context, QueryIntent intent) {
        String prompt = buildPrompt(query, context);

        return chatClient.prompt()
                .system(systemPrompt)
                .user(prompt)
                .advisors(new SimpleLoggerAdvisor())
                .call()
                .content();
    }

    private String buildPrompt(String query, String context) {
        return String.format("""
                用户查询：%s

                %s

                请根据以上 Issue 信息，回答用户的问题。
                如果找到了相关的 Issue，请提供：
                1. 问题原因分析
                2. 解决方案或 workaround
                3. 相关 Issue 的链接

                如果没有找到完全匹配的 Issue，请说明并给出排查建议。
                """, query, context);
    }

    private AgentResponse.IssueResult toIssueResult(GitLabIssue issue) {
        return AgentResponse.IssueResult.builder()
                .issueId(issue.getIssueId())
                .title(issue.getTitle())
                .state(issue.getState())
                .labels(issue.getLabels())
                .url(issue.getWebUrl())
                .author(issue.getAuthor())
                .similarity(0.0)
                .build();
    }

    private String buildDefaultSystemPrompt() {
        return """
                你是一位资深的研发问题排查专家，擅长分析和定位 GitLab Issue 中的技术问题。
                你的职责是：
                1. 理解用户描述的问题症状
                2. 从提供的 Issue 列表中找出最相关的案例
                3. 分析问题根因并给出解决方案
                4. 如果信息不足，给出排查方向和建议

                回答规则：
                - 使用中文 Markdown 格式回答
                - 给出明确、可执行的建议
                - 引用具体的 Issue ID 和链接
                - 如果不确定，明确告知用户
                """;
    }

    // ==================== 内部记录 ====================

    public record QueryIntent(IntentType type, String extractedId) {
    }

    public enum IntentType {
        SPECIFIC_ID("特定ID查询"),
        KEYWORD_SEARCH("关键词检索"),
        NATURAL_LANGUAGE("语义检索"),
        COMPLEX_ANALYSIS("复杂分析");

        private final String label;

        IntentType(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }
}
