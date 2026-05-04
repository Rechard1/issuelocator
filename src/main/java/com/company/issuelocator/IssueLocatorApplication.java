package com.company.issuelocator;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * IssueLocator LLM Agent 启动类
 *
 * @author 技术架构部
 */
@EnableAsync
@EnableCaching
@EnableScheduling
@SpringBootApplication(scanBasePackages = "com.company.issuelocator")
public class IssueLocatorApplication {

    public static void main(String[] args) {
        SpringApplication.run(IssueLocatorApplication.class, args);
    }
}
