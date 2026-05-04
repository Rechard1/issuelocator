package com.company.issuelocator.domain.repository;

import com.company.issuelocator.domain.entity.IssueComment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Issue 评论仓库接口
 */
@Repository
public interface IssueCommentRepository extends JpaRepository<IssueComment, Long> {

    List<IssueComment> findByIssueIdOrderByCreatedAtAsc(String issueId);

    void deleteByIssueId(String issueId);
}
