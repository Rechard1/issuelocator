package com.company.issuelocator.infrastructure.gitlab;

import com.company.issuelocator.infrastructure.config.GitLabProperties;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * GitLab API 客户端
 * <p>
 * 基于 WebClient 的响应式 HTTP 客户端，封装 GitLab REST API 调用。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GitLabApiClient {

    private final GitLabProperties gitLabProperties;

    private WebClient getWebClient() {
        return WebClient.builder()
                .baseUrl(gitLabProperties.getUrl() + "/api/v4")
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + gitLabProperties.getToken())
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    /**
     * 获取项目列表
     */
    public List<JsonNode> listProjects(int page, int perPage) {
        return getWebClient()
                .get()
                .uri(uriBuilder -> uriBuilder
                        .path("/projects")
                        .queryParam("membership", true)
                        .queryParam("per_page", perPage)
                        .queryParam("page", page)
                        .queryParam("order_by", "last_activity_at")
                        .queryParam("sort", "desc")
                        .build())
                .retrieve()
                .bodyToFlux(JsonNode.class)
                .collectList()
                .block(Duration.ofSeconds(30));
    }

    /**
     * 获取项目的 Issue 列表
     */
    public List<JsonNode> listIssues(String projectId, String state, int page, int perPage) {
        // 对项目 ID 进行 URL 编码（处理 namespace/project 路径格式）
        String encodedProjectId = projectId.replace("/", "%2F");
        return getWebClient()
                .get()
                .uri(uriBuilder -> uriBuilder
                        .path("/projects/{projectId}/issues")
                        .queryParam("state", state)
                        .queryParam("per_page", perPage)
                        .queryParam("page", page)
                        .queryParam("order_by", "updated_at")
                        .queryParam("sort", "desc")
                        .build(encodedProjectId))
                .retrieve()
                .bodyToFlux(JsonNode.class)
                .collectList()
                .block(Duration.ofSeconds(30));
    }

    /**
     * 获取单个 Issue 详情
     */
    public JsonNode getIssue(String projectId, Integer iid) {
        String encodedProjectId = projectId.replace("/", "%2F");
        return getWebClient()
                .get()
                .uri("/projects/{projectId}/issues/{iid}", encodedProjectId, iid)
                .retrieve()
                .bodyToMono(JsonNode.class)
                .block(Duration.ofSeconds(15));
    }

    /**
     * 获取 Issue 评论
     */
    public List<JsonNode> listIssueNotes(String projectId, Integer iid) {
        String encodedProjectId = projectId.replace("/", "%2F");
        List<JsonNode> result = getWebClient()
                .get()
                .uri("/projects/{projectId}/issues/{iid}/notes?per_page=100", encodedProjectId, iid)
                .retrieve()
                .bodyToFlux(JsonNode.class)
                .collectList()
                .block(Duration.ofSeconds(15));
        return result != null ? result : new ArrayList<>();
    }

    /**
     * 分页获取所有 Issue（自动翻页）
     */
    public List<JsonNode> fetchAllIssues(String projectId, String state, int maxIssues) {
        List<JsonNode> allIssues = new ArrayList<>();
        int page = 1;
        int perPage = gitLabProperties.getSync().getPageSize();

        while (allIssues.size() < maxIssues) {
            List<JsonNode> pageIssues = listIssues(projectId, state, page, perPage);
            if (pageIssues == null || pageIssues.isEmpty()) {
                break;
            }
            allIssues.addAll(pageIssues);
            if (pageIssues.size() < perPage) {
                break; // 最后一页
            }
            page++;

            // 防止无限循环
            if (page > (maxIssues / perPage) + 2) {
                log.warn("达到最大翻页限制，projectId={}", projectId);
                break;
            }
        }

        if (allIssues.size() > maxIssues) {
            return allIssues.subList(0, maxIssues);
        }
        return allIssues;
    }

    /**
     * 健康检查
     */
    public boolean healthCheck() {
        try {
            getWebClient()
                    .get()
                    .uri("/user")
                    .retrieve()
                    .bodyToMono(JsonNode.class)
                    .block(Duration.ofSeconds(5));
            return true;
        } catch (Exception e) {
            log.error("GitLab API 健康检查失败: {}", e.getMessage());
            return false;
        }
    }
}
