package com.pvsystem.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 演示：标定文件落盘目录
 */
@Data
@ConfigurationProperties(prefix = "pv.demo")
public class PvDemoProperties {

    private String calibrationDir = System.getProperty("user.home") + "/pv-system/calibration";

    /**
     * 是否启用 GPU 加速畸变校正（Demo：真实算力由原生/GPU 插件承载；此处控制管线展示与路由逻辑）
     */
    private boolean gpuAccelerationEnabled = true;

    /**
     * 可选：环境变量 PV_GPU_AVAILABLE=0 时强制视为不可用，便于演示降级路径
     */
    private boolean honorGpuEnvOverride = true;

    /**
     * 启动时是否从磁盘重新校验已持久化的标定文件（失败则告警，并尽量保留库内已校验参数快照）。
     */
    private boolean distortionStartupRevalidate = true;

    /**
     * 畸变 remap 链路是否在 FFmpeg 主输入上尝试 {@code -hwaccel cuda}（需本机 FFmpeg/NVIDIA 支持，默认关闭）。
     */
    private boolean distortionFfmpegHwaccel = false;

    /**
     * 启动时若库中尚无演示标记记录，则插入一条「融合摄像机故障降级」假告警，便于在「设备标注与告警」页联调展示。
     * 生产环境请在 application-local.yml 中设为 false。
     */
    private boolean fusionDegradationDemoAlarmSeed = true;

    /**
     * 启动时写入多条参数各异的摄像机演示设备，供「设备状态监控」页展示在线/降级/离线三色与指标。
     * 生产环境请在 application-local.yml 中设为 false。
     */
    private boolean monitorDemoDeviceSeed = true;
}
