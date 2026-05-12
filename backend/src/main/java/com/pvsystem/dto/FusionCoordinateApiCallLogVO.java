package com.pvsystem.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class FusionCoordinateApiCallLogVO {

    private Long id;
    private LocalDateTime callTime;
    private String callerSystemId;
    private String tokenMasked;
    private Long configId;
    private Boolean success;
    private Integer httpStatus;
    private Long durationMs;
    private String errorMessage;
}
