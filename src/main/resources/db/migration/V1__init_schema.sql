CREATE EXTENSION IF NOT EXISTS vector;

-- ==================== 核心 Issue 表 ====================
CREATE TABLE IF NOT EXISTS gitlab_issues (
    issue_id VARCHAR(128) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL,
    project_path VARCHAR(256),
    iid INTEGER,
    title VARCHAR(512) NOT NULL,
    description TEXT,
    state VARCHAR(16),
    labels JSONB DEFAULT '[]',
    author VARCHAR(128),
    assignee VARCHAR(128),
    milestone VARCHAR(128),
    web_url VARCHAR(512),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    closed_at TIMESTAMP,
    synced BOOLEAN DEFAULT FALSE,
    embedding_version BIGINT DEFAULT 0,
    db_created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    db_updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 索引
CREATE INDEX IF NOT EXISTS idx_project_id ON gitlab_issues(project_id);
CREATE INDEX IF NOT EXISTS idx_state ON gitlab_issues(state);
CREATE INDEX IF NOT EXISTS idx_labels ON gitlab_issues USING GIN(labels);
CREATE INDEX IF NOT EXISTS idx_author ON gitlab_issues(author);
CREATE INDEX IF NOT EXISTS idx_synced ON gitlab_issues(synced);
CREATE INDEX IF NOT EXISTS idx_created_at ON gitlab_issues(created_at);

-- 全文搜索索引（PostgreSQL 中文支持）
-- 注意：需要额外安装 zhparser 或使用 simple 解析器
CREATE INDEX IF NOT EXISTS idx_title_fulltext ON gitlab_issues USING GIN(to_tsvector('simple', title));
CREATE INDEX IF NOT EXISTS idx_desc_fulltext ON gitlab_issues USING GIN(to_tsvector('simple', COALESCE(description, '')));

-- ==================== 评论表 ====================
CREATE TABLE IF NOT EXISTS issue_comments (
    id BIGSERIAL PRIMARY KEY,
    issue_id VARCHAR(128) NOT NULL REFERENCES gitlab_issues(issue_id) ON DELETE CASCADE,
    gitlab_note_id BIGINT,
    body TEXT,
    author VARCHAR(128),
    system BOOLEAN DEFAULT FALSE,
    created_at TIMESTAMP,
    db_created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    db_updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_comment_issue_id ON issue_comments(issue_id);
CREATE INDEX IF NOT EXISTS idx_comment_created_at ON issue_comments(created_at);

-- ==================== 同步任务表 ====================
CREATE TABLE IF NOT EXISTS sync_tasks (
    id BIGSERIAL PRIMARY KEY,
    task_type VARCHAR(16),
    project_path VARCHAR(256),
    status VARCHAR(16),
    issue_count INTEGER DEFAULT 0,
    error_msg TEXT,
    started_at TIMESTAMP,
    finished_at TIMESTAMP,
    db_created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    db_updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- ==================== 向量存储表（Spring AI 自动管理，这里预留扩展） ====================
-- Spring AI PgVectorStore 会自动创建 issue_embeddings 表
-- 如果需要自定义，可以在这里添加扩展字段

-- 触发器：自动更新 db_updated_at
CREATE OR REPLACE FUNCTION update_modified_column()
RETURNS TRIGGER AS $$
BEGIN
    NEW.db_updated_at = CURRENT_TIMESTAMP;
    RETURN NEW;
END;
$$ language 'plpgsql';

DROP TRIGGER IF EXISTS update_gitlab_issues_modtime ON gitlab_issues;
CREATE TRIGGER update_gitlab_issues_modtime
    BEFORE UPDATE ON gitlab_issues
    FOR EACH ROW EXECUTE FUNCTION update_modified_column();

DROP TRIGGER IF EXISTS update_issue_comments_modtime ON issue_comments;
CREATE TRIGGER update_issue_comments_modtime
    BEFORE UPDATE ON issue_comments
    FOR EACH ROW EXECUTE FUNCTION update_modified_column();

DROP TRIGGER IF EXISTS update_sync_tasks_modtime ON sync_tasks;
CREATE TRIGGER update_sync_tasks_modtime
    BEFORE UPDATE ON sync_tasks
    FOR EACH ROW EXECUTE FUNCTION update_modified_column();
