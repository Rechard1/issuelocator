package com.company.issuelocator.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * Issue 查询请求 DTO
 */
@Data
public class IssueQueryRequest {

    /** 用户查询文本 */
    @NotBlank(message = "查询内容不能为空")
    @Size(max = 2000, message = "查询内容不能超过 2000 字符")
    private String query;

    /** 指定项目范围（为空则查询所有已同步项目） */
    private List<String> projectIds;

    /** 过滤条件 */
    private QueryFilters filters;

    /** 是否使用流式输出 */
    private Boolean stream = false;

    @Data
    public static class QueryFilters {
        /** 状态：opened / closed / all */
        private String state = "all";

        /** 标签过滤 */
        private List<String> labels;

        /** 时间范围：last_7_days / last_30_days / last_3_months / all */
        private String dateRange = "all";

        /** 作者 */
        private String author;
    }
}
