# IssueLocator LLM Agent

基于 **Spring AI Alibaba** + **DeepSeek R1-70B** 的 GitLab Issue 快速定位智能体。

## 技术架构

```
+------------------+     +------------------+     +------------------+
|   Web Console    |     |    Chat Bot      |     |   IDE Plugin     |
+------------------+     +------------------+     +------------------+
         |                        |                        |
         +------------------------+------------------------+
                                  |
                    +-------------+-------------+
                    |  IssueLocator API (8080)  |
                    |  Spring Boot + SAA        |
                    +-------------+-------------+
                                  |
        +-------------------------+-------------------------+
        |                         |                         |
+-------v--------+    +----------v----------+    +---------v--------+
| Agent Service  |    |   RAG Pipeline      |    | GitLab Service   |
| (Intent/Reason)|    | (Vector + Fulltext) |    | (Sync/Fetch)     |
+----------------+    +----------+----------+    +------------------+
        |                        |                         |
        |            +-----------v------------+            |
        |            |  pgvector / Redis      |            |
        |            +------------------------+            |
        |                                                  |
+-------v--------+                               +---------v--------+
| vLLM/Ollama    |                               | GitLab Server    |
| DeepSeek R1-70B|                               | (Company GitLab) |
| (OpenAI API)   |                               |                  |
+----------------+                               +------------------+
```

## 核心技术栈

| 层次 | 技术选型 | 说明 |
|------|---------|------|
| AI 框架 | Spring AI Alibaba 1.0.0-M5.1 | 统一 AI 抽象层 |
| LLM 推理 | DeepSeek R1-70B (vLLM) | 本地部署，OpenAI 兼容 API |
| Embedding | nomic-embed-text (Ollama) | 本地向量生成 |
| 向量存储 | PostgreSQL + pgvector | 企业级向量数据库 |
| 缓存 | Redis 7 | 多级缓存 |
| 框架 | Spring Boot 3.3.x | 微服务框架 |

## 快速开始

### 1. 环境准备

#### 1.1 启动基础设施

```bash
cd docker
docker-compose up -d postgres redis
```

#### 1.2 启动本地模型服务

**方式一：vLLM（推荐生产环境）**

```bash
# 启动 vLLM 服务（需要 GPU）
vllm serve /models/DeepSeek-R1-Distill-Llama-70B \
    --tensor-parallel-size 2 \
    --quantization awq \
    --max-model-len 8192 \
    --port 8000
```

**方式二：Ollama（开发测试）**

```bash
# 安装 Ollama
ollama run deepseek-r1:70b

# 启动 Embedding 模型
ollama pull nomic-embed-text
```

### 2. 配置应用

编辑 `src/main/resources/application.yml` 或设置环境变量：

```yaml
spring:
  ai:
    openai:
      base-url: http://localhost:8000/v1  # vLLM OpenAI 兼容接口
    ollama:
      base-url: http://localhost:11434     # Ollama Embedding

gitlab:
  url: https://gitlab.company.com
  token: glpat-your-token-here
```

### 3. 编译运行

```bash
# 编译
mvn clean package -DskipTests

# 运行
java -jar target/issuelocator-1.0.0-SNAPSHOT.jar

# 或使用 Spring Boot 插件
mvn spring-boot:run
```

### 4. Docker 部署

```bash
# 构建镜像
docker build -t issuelocator:1.0 .

# 运行（需传入环境变量）
docker run -d \
  -p 8080:8080 \
  -e GITLAB_URL=https://gitlab.company.com \
  -e GITLAB_TOKEN=glpat-your-token \
  -e MODEL_HOST=host.docker.internal \
  -e MODEL_PORT=8000 \
  --name issuelocator \
  issuelocator:1.0
```

## API 接口

### 智能查询

```bash
curl -X POST http://localhost:8080/api/v1/query \
  -H "Content-Type: application/json" \
  -d '{
    "query": "登录按钮点击没反应，前端 Vue3",
    "projectIds": ["frontend-app"],
    "stream": false
  }'
```

### 流式查询（SSE）

```bash
curl -X POST http://localhost:8080/api/v1/query/stream \
  -H "Content-Type: application/json" \
  -d '{
    "query": "分析一下最近的高 P 故障",
    "projectIds": ["api-gateway", "order-service"]
  }'
```

### 触发同步

```bash
curl -X POST http://localhost:8080/api/v1/sync \
  -H "Content-Type: application/json" \
  -d '{
    "projectPath": "group/project-name",
    "syncType": "FULL"
  }'
```

### 获取统计

```bash
curl http://localhost:8080/api/v1/stats
```

### 健康检查

```bash
curl http://localhost:8080/actuator/health
curl http://localhost:8080/actuator/metrics
```

## 工程结构

```
issuelocator/
├── pom.xml                              # Maven 配置
├── Dockerfile                           # 容器镜像
├── src/
│   └── main/
│       ├── java/com/company/issuelocator/
│       │   ├── IssueLocatorApplication.java          # 启动类
│       │   ├── api/                                 # API 层
│       │   │   ├── controller/
│       │   │   │   └── IssueQueryController.java    # REST 控制器
│       │   │   ├── dto/
│       │   │   │   ├── IssueQueryRequest.java       # 查询请求 DTO
│       │   │   │   ├── IssueQueryResponse.java      # 查询响应 DTO
│       │   │   │   └── SyncRequest.java             # 同步请求 DTO
│       │   │   └── exception/
│       │   │       └── GlobalExceptionHandler.java  # 全局异常处理
│       │   ├── application/                         # 应用服务层
│       │   │   ├── agent/
│       │   │   │   ├── IssueAgentService.java       # Agent 核心服务
│       │   │   │   └── AgentResponse.java           # Agent 响应 VO
│       │   │   ├── gitlab/
│       │   │   │   └── IssueSyncService.java        # GitLab 同步服务
│       │   │   └── rag/
│       │   │       ├── RagSearchService.java        # RAG 检索服务
│       │   │       └── VectorSyncService.java       # 向量同步服务
│       │   ├── domain/                              # 领域层
│       │   │   ├── entity/
│       │   │   │   ├── GitLabIssue.java             # Issue 实体
│       │   │   │   ├── IssueComment.java              # 评论实体
│       │   │   │   └── SyncTask.java                # 同步任务实体
│       │   │   └── repository/
│       │   │       ├── GitLabIssueRepository.java   # Issue 仓库
│       │   │       ├── IssueCommentRepository.java  # 评论仓库
│       │   │       └── SyncTaskRepository.java      # 任务仓库
│       │   └── infrastructure/                      # 基础设施层
│       │       ├── config/
│       │       │   ├── GitLabProperties.java        # GitLab 配置
│       │       │   ├── RagProperties.java           # RAG 配置
│       │       │   ├── AgentProperties.java         # Agent 配置
│       │       │   ├── AiInfrastructureConfig.java  # AI 组件配置
│       │       │   └── ExecutorConfig.java          # 线程池配置
│       │       ├── gitlab/
│       │       │   └── GitLabApiClient.java         # GitLab HTTP 客户端
│       │       └── vector/
│       │           └── IssueVectorMapper.java       # 向量映射器
│       └── resources/
│           ├── application.yml                      # 主配置
│           ├── prompts/
│           │   └── agent-system-prompt.st           # Agent 提示词模板
│           └── db/migration/
│               └── V1__init_schema.sql              # 数据库初始化
└── docker/
    └── docker-compose.yml                           # 基础设施编排
```

## 配置说明

### 模型服务配置

| 环境变量 | 说明 | 默认值 |
|---------|------|--------|
| `MODEL_HOST` | LLM 服务地址 | `localhost` |
| `MODEL_PORT` | LLM 服务端口 | `8000` |
| `MODEL_NAME` | 模型名称 | `deepseek-r1` |
| `OLLAMA_HOST` | Ollama 地址（Embedding） | `localhost` |
| `OLLAMA_PORT` | Ollama 端口 | `11434` |
| `EMBEDDING_MODEL` | Embedding 模型 | `nomic-embed-text:latest` |

### GitLab 配置

| 环境变量 | 说明 | 必填 |
|---------|------|------|
| `GITLAB_URL` | GitLab 实例地址 | 是 |
| `GITLAB_TOKEN` | API Token | 是 |

### 数据库配置

| 环境变量 | 说明 | 默认值 |
|---------|------|--------|
| `DB_HOST` | PostgreSQL 地址 | `localhost` |
| `DB_PORT` | PostgreSQL 端口 | `5432` |
| `DB_NAME` | 数据库名 | `issuelocator` |
| `DB_USER` | 用户名 | `issuelocator` |
| `DB_PASSWORD` | 密码 | `issuelocator` |

## 核心特性

### 1. 智能意图识别

Agent 自动识别用户查询意图：
- **特定 ID 查询**：`#1284` → 直接定位 Issue
- **关键词检索**：`登录 bug` → 数据库全文检索
- **语义检索**：`前端点击没反应` → 向量相似度检索
- **复杂分析**：`分析一下故障根因` → 多策略组合 + LLM 推理

### 2. RAG 检索增强

```
用户查询 → 意图分析 → 检索策略选择 → 向量/全文检索 → 结果合并 → LLM 生成回答
```

### 3. 混合检索策略

| 策略 | 适用场景 | 实现方式 |
|------|---------|---------|
| 向量检索 | 语义理解、自然语言描述 | pgvector + HNSW |
| 全文检索 | 精确关键词、错误码 | PostgreSQL ILIKE + GIN |
| 混合检索 | 复杂查询 | 向量 + 全文合并去重 |

### 4. 增量同步机制

- **全量同步**：项目初始化时执行
- **增量同步**：定时任务每 30 分钟执行
- **Webhook 扩展点**：预留 GitLab Webhook 接口
- **向量同步**：异步批量向量化，5 分钟检查周期

## 监控指标

通过 `/actuator/metrics` 暴露：

- `issuelocator.query.count` - 查询次数
- `issuelocator.query.duration` - 查询耗时
- `issuelocator.sync.issues` - 同步 Issue 数
- `issuelocator.vector.sync.count` - 向量同步数

Prometheus 格式：`/actuator/prometheus`

## 常见问题

### Q: 本地模型推理很慢？

A: 建议：
1. 使用 vLLM 的 PagedAttention 加速
2. 启用 INT4/INT8 量化
3. 配置多 GPU 张量并行 (`tensor-parallel-size`)
4. 使用 Redis 缓存常见查询结果

### Q: 向量检索精度不够？

A: 建议：
1. 调整 `rag.similarity-threshold`（默认 0.6）
2. 启用查询扩展 (`rag.query-expansion-enabled`)
3. 检查 Embedding 模型是否匹配（nomic-embed-text 推荐）
4. 定期重建 HNSW 索引

### Q: GitLab Token 权限不足？

A: Token 需要以下权限：
- `read_api` - 读取 API
- `read_repository` - 读取仓库

在 GitLab → 用户设置 → Access Tokens 中创建。

## 贡献

欢迎提交 Issue 和 PR！

## 许可证

MIT License
