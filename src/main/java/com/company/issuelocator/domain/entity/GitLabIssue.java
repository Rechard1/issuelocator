package com.company.issuelocator.domain.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * GitLab Issue 领域实体
 */
@Entity
@Table(name = "gitlab_issues", indexes = {
    @Index(name = "idx_project_id", columnList = "projectId"),
    @Index(name = "idx_state", columnList = "state"),
    @Index(name = "idx_labels", columnList = "labels"),
    @Index(name = "idx_author", columnList = "author"),
    @Index(name = "idx_synced", columnList = "synced"),
    @Index(name = "idx_created_at", columnList = "createdAt"),
    @Index(name = "idx_title_fulltext", columnList = "title"),
    @Index(name = "idx_desc_fulltext", columnList = "description")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GitLabIssue {

    @Id
    @Column(name = "issue_id", length = 128)
    private String issueId;

    /** GitLab 项目 ID */
    @Column(name = "project_id", length = 64, nullable = false)
    private String projectId;

    /** 项目路径（如 group/project-name） */
    @Column(name = "project_path", length = 256)
    private String projectPath;

    /** Issue IID（项目内自增 ID） */
    @Column(name = "iid")
    private Integer iid;

    /** 标题 */
    @Column(name = "title", length = 512, nullable = false)
    private String title;

    /** 描述 */
    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    /** 状态：opened / closed */
    @Column(name = "state", length = 16)
    private String state;

    /** 标签（JSON 数组存储） */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "labels", columnDefinition = "jsonb")
    private List<String> labels = new ArrayList<>();

    /** 创建者 */
    @Column(name = "author", length = 128)
    private String author;

    /** 指派者 */
    @Column(name = "assignee", length = 128)
    private String assignee;

    /** Milestone */
    @Column(name = "milestone", length = 128)
    private String milestone;

    /** Web URL */
    @Column(name = "web_url", length = 512)
    private String webUrl;

    /** 创建时间 */
    @Column(name = "created_at")
    private LocalDateTime createdAt;

    /** 更新时间 */
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /** 关闭时间 */
    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    /** 是否已同步到向量库 */
    @Column(name = "synced")
    private Boolean synced = false;

    /** 向量化版本（用于增量更新判断） */
    @Column(name = "embedding_version")
    private Long embeddingVersion = 0L;

    /** 关联评论 */
    @OneToMany(mappedBy = "issue", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    @OrderBy("createdAt ASC")
    private List<IssueComment> comments = new ArrayList<>();

    @CreationTimestamp
    @Column(name = "db_created_at", updatable = false)
    private LocalDateTime dbCreatedAt;

    @UpdateTimestamp
    @Column(name = "db_updated_at")
    private LocalDateTime dbUpdatedAt;

    /**
     * 获取用于向量化的完整文本
     */
    public String toEmbeddingText() {
        StringBuilder sb = new StringBuilder();
        sb.append("Title: ").append(title).append("\n");
        if (description != null) {
            sb.append("Description: ").append(description).append("\n");
        }
        if (labels != null && !labels.isEmpty()) {
            sb.append("Labels: ").append(String.join(", ", labels)).append("\n");
        }
        return sb.toString();
    }

    /**
     * 获取用于展示的简要信息
     */
    public String toSummary() {
        return String.format("[%s] #%d %s (%s)", projectPath, iid, title, state);
    }
}
