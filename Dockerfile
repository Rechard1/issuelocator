# 多阶段构建：使用 Maven 构建
FROM maven:3.9-eclipse-temurin-17-alpine AS builder
WORKDIR /build
COPY pom.xml .
COPY src ./src
# 使用国内镜像加速构建（可选）
RUN mvn clean package -DskipTests -Dmaven.repo.local=/tmp/m2

# 运行阶段
FROM eclipse-temurin:17-jre-alpine
WORKDIR /app

# 安装必要的工具
RUN apk add --no-cache curl

# 从构建阶段复制 jar
COPY --from=builder /build/target/issuelocator-*.jar app.jar

# 健康检查
HEALTHCHECK --interval=30s --timeout=10s --start-period=60s --retries=3 \
    CMD curl -f http://localhost:8080/actuator/health || exit 1

# JVM 参数可通过环境变量注入
ENV JAVA_OPTS=""

EXPOSE 8080

ENTRYPOINT exec java $JAVA_OPTS -jar app.jar
