package com.company.issuelocator.domain.repository;

import com.company.issuelocator.domain.entity.SyncTask;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 同步任务仓库接口
 */
@Repository
public interface SyncTaskRepository extends JpaRepository<SyncTask, Long> {

    List<SyncTask> findTop10ByOrderByDbCreatedAtDesc();

    List<SyncTask> findByProjectPathAndStatusOrderByDbCreatedAtDesc(String projectPath, String status);
}
