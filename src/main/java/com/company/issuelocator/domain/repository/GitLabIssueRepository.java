package com.company.issuelocator.domain.repository;

import com.company.issuelocator.domain.entity.GitLabIssue;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * GitLab Issue 仓库接口
 */
@Repository
public interface GitLabIssueRepository extends JpaRepository<GitLabIssue, String>,
        JpaSpecificationExecutor<GitLabIssue> {

    Optional<GitLabIssue> findByProjectIdAndIid(String projectId, Integer iid);

    List<GitLabIssue> findByProjectId(String projectId);

    Page<GitLabIssue> findByProjectId(String projectId, Pageable pageable);

    List<GitLabIssue> findBySyncedFalse();

    List<GitLabIssue> findBySyncedFalseAndProjectIdIn(List<String> projectIds);

    @Modifying
    @Query("UPDATE GitLabIssue i SET i.synced = true, i.embeddingVersion = :version WHERE i.issueId = :issueId")
    void markSynced(@Param("issueId") String issueId, @Param("version") Long version);

    @Modifying
    @Query("UPDATE GitLabIssue i SET i.synced = false WHERE i.updatedAt > :since")
    void markOutOfSyncSince(@Param("since") LocalDateTime since);

    @Query(value = """
            SELECT * FROM gitlab_issues
            WHERE project_id = :projectId
            AND (title ILIKE '%' || :keyword || '%' OR description ILIKE '%' || :keyword || '%')
            ORDER BY updated_at DESC
            LIMIT :limit
            """, nativeQuery = true)
    List<GitLabIssue> searchByKeyword(@Param("projectId") String projectId,
                                      @Param("keyword") String keyword,
                                      @Param("limit") int limit);

    @Query(value = """
            SELECT * FROM gitlab_issues
            WHERE title ILIKE '%' || :keyword || '%' OR description ILIKE '%' || :keyword || '%'
            ORDER BY updated_at DESC
            LIMIT :limit
            """, nativeQuery = true)
    List<GitLabIssue> searchByKeywordGlobal(@Param("keyword") String keyword,
                                            @Param("limit") int limit);

    @Query("SELECT COUNT(i) FROM GitLabIssue i WHERE i.projectId = :projectId")
    long countByProjectId(@Param("projectId") String projectId);

    @Query("SELECT COUNT(i) FROM GitLabIssue i WHERE i.synced = true")
    long countSynced();

    @Query("SELECT DISTINCT i.projectId FROM GitLabIssue i")
    List<String> findAllProjectIds();
}
