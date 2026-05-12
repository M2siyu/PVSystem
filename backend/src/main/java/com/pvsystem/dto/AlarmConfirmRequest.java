package com.pvsystem.dto;

import lombok.Data;

/**
 * 告警处置请求体。
 */
@Data
public class AlarmConfirmRequest {

    private String user;

    private String handleResult;
}
