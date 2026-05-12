package com.pvsystem.dto;

import lombok.Data;

@Data
public class StreamBitrateConfigDTO {

    /** ABR | FIXED */
    private String bitrateMode;

    /** 固定码率（kbps），仅 FIXED 模式必填 */
    private Integer fixedBitrateKbps;
}
