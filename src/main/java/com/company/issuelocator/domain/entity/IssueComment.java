package com.company.issuelocator.domain.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Issue 评论领域实体
 */
@Entity
@Table(name = "issue_comments", indexes = {
    @Index(name = "idx_issue_id", columnList = "issueId"),
    @Index(name = "idx_created_at", columnList = "createdAt")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class IssueComment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 关联 Issue ID */
    @Column(name = "issue_id", length = 128, nullable = false)
    private String issueId;

    /** GitLab 评论 ID */
    @Column(name = "gitlab_note_id")
    private Long gitlabNoteId;

    /** 评论内容 */
    @Column(name = "body", columnDefinition = "TEXT")
    private String body;

    /** 评论作者 */
    @Column(name = "author", length = 128)
    private String author;

    /** 是否系统生成 */
    @Column(name = "system")
    private Boolean system = false;

    /** 评论时间 */
    @Column(name = "created_at")
    private LocalDateTime createdAt;

    /** 关联 Issue（非强制，用于级联操作） */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "issue_id", referencedColumnName = "issue_id", insertable = false, updatable = false)
    private GitLabIssue issue;

    @CreationTimestamp
    @Column(name = "db_created_at", updatable = false)
    private LocalDateTime dbCreatedAt;

    @UpdateTimestamp
    @Column(name = "db_updated_at")
    private LocalDateTime dbUpdatedAt;
}
