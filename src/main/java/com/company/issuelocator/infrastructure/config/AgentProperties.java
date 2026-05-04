package com.company.issuelocator.infrastructure.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Agent 配置属性
 */
@Data
@Component
@ConfigurationProperties(prefix = "agent")
public class AgentProperties {

    /** 最大迭代步数 */
    private int maxIterations = 5;

    /** 工具调用超时（秒） */
    private int toolTimeoutSeconds = 10;

    /** 系统提示词模板路径 */
    private String systemPromptTemplate = "classpath:prompts/agent-system-prompt.st";
}
