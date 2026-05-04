package com.company.issuelocator.domain.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Issue 同步任务记录
 */
@Entity
@Table(name = "sync_tasks")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SyncTask {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 任务类型：FULL / INCREMENTAL */
    @Column(name = "task_type", length = 16)
    private String taskType;

    /** 项目路径 */
    @Column(name = "project_path", length = 256)
    private String projectPath;

    /** 任务状态：PENDING / RUNNING / SUCCESS / FAILED */
    @Column(name = "status", length = 16)
    private String status;

    /** 同步 Issue 数量 */
    @Column(name = "issue_count")
    private Integer issueCount = 0;

    /** 失败原因 */
    @Column(name = "error_msg", columnDefinition = "TEXT")
    private String errorMsg;

    /** 开始时间 */
    @Column(name = "started_at")
    private LocalDateTime startedAt;

    /** 结束时间 */
    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @CreationTimestamp
    @Column(name = "db_created_at", updatable = false)
    private LocalDateTime dbCreatedAt;

    @UpdateTimestamp
    @Column(name = "db_updated_at")
    private LocalDateTime dbUpdatedAt;
}
