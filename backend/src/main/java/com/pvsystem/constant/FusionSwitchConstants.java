package com.pvsystem.constant;

/**
 * 融合方案切换模式与触发来源（RX-FR2.2）。
 */
public final class FusionSwitchConstants {

    /** 立即切换：快速切源，可能出现短暂黑帧 */
    public static final int MODE_IMMEDIATE = 0;

    /** 平滑切换：渐进过渡（Demo 中以可配置时长示意） */
    public static final int MODE_SMOOTH = 1;

    public static final String TRIGGER_MANUAL = "MANUAL";

    public static final String TRIGGER_API = "API";

    private FusionSwitchConstants() {
    }
}
