package com.company.issuelocator.infrastructure.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * GitLab 配置属性
 */
@Data
@Component
@ConfigurationProperties(prefix = "gitlab")
public class GitLabProperties {

    /** GitLab 实例地址 */
    private String url;

    /** API Token */
    private String token;

    /** 同步配置 */
    private SyncConfig sync = new SyncConfig();

    @Data
    public static class SyncConfig {
        /** 每个项目最多拉取 Issue 数 */
        private int maxIssuesPerProject = 5000;

        /** 分页大小 */
        private int pageSize = 100;

        /** 增量同步间隔（分钟） */
        private int incrementalIntervalMinutes = 30;

        /** 并发项目数 */
        private int concurrentProjects = 3;

        /** 指定同步的项目列表（为空则同步所有可见项目） */
        private List<String> projects = new ArrayList<>();
    }
}
