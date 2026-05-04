package com.company.issuelocator.api.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 同步请求 DTO
 */
@Data
public class SyncRequest {

    /** 项目路径（如 group/project-name），为空则同步所有项目 */
    private String projectPath;

    /** 同步类型：FULL / INCREMENTAL */
    @NotBlank
    private String syncType = "INCREMENTAL";
}
