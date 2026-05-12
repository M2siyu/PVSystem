package com.pvsystem.constant;

/**
 * 融合点坐标对外 API（RX-FR2.4）固定提示文案，与需求规格一致。
 */
public final class FusionCoordinateApiConstants {

    private FusionCoordinateApiConstants() {
    }

    /** 可选请求头：调用方系统标识（数字仿真支撑系统 / 全景资源仿真模拟系统等） */
    public static final String HEADER_CALLER_SYSTEM = "X-Caller-System";

    public static final String MSG_TOKEN_INVALID =
            "Token无效或已过期，请重新鉴权";

    public static final String MSG_CONFIG_INVALID =
            "config_id不存在，请核查方案ID后重试";
}
