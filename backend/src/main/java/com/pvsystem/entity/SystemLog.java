package com.pvsystem.entity;

import lombok.Data;
import java.time.LocalDateTime;

/**
 * 系统日志实体类
 */
@Data
public class SystemLog {

    private Long id;

    private String logType;

    private String operationType;

    private String operator;

    private String operationContent;

    private String operationResult;

    private String ipAddress;

    private LocalDateTime operationTime;

    private String remark;
}
