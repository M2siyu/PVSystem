package com.pvsystem.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * 视频接入与 HLS 预览相关配置（依赖本机 FFmpeg/ffprobe）。
 */
@Data
@ConfigurationProperties(prefix = "pv.video")
public class PvVideoProperties {

    /**
     * ffmpeg 可执行文件路径；默认从 PATH 查找。
     */
    private String ffmpegPath = "ffmpeg";

    /**
     * ffprobe 可执行文件路径。
     */
    private String ffprobePath = "ffprobe";

    /**
     * HLS 切片输出根目录（绝对路径推荐）。
     */
    private String hlsOutputDir = System.getProperty("java.io.tmpdir") + "/pv-system/hls";

    /**
     * 对外拼接流地址时使用（不含路径前缀），例如 http://192.168.1.10:8080
     */
    private String publicBaseUrl = "http://localhost:8080";

    /**
     * 全景测试流 ID（与分发页展示的 HLS 路径对应）。
     */
    private String panoramaStreamId = "panorama";

    /**
     * RTSP 拉流超时（毫秒）。
     */
    private int rtspTimeoutMs = 15000;

    /**
     * 无法直连复制视频轨时是否转码为 H.264（更耗 CPU，兼容性更好）。
     */
    private boolean transcodeToH264 = false;

    /**
     * HLS 单段时长（秒）。
     */
    private int hlsTimeSeconds = 2;

    /**
     * HLS 播放列表保留段数。
     */
    private int hlsListSize = 8;

    /**
     * 视频流分发（多协议、负载均衡、ABR）演示参数；生产对接 SRS/ZLM 等仍以流媒体集群为准。
     */
    private Distribution distribution = new Distribution();

    /**
     * 启用后预览走 FFmpeg → RTMP → SRS/ZLM，由流媒体服务器输出 HLS / HTTP-FLV / WebRTC。
     */
    private MediaServer mediaServer = new MediaServer();

    @Data
    public static class MediaServer {

        private boolean enabled = false;

        /** 例如 rtmp://127.0.0.1:1935/live ，流名称由前缀+设备 ID 拼接 */
        private String rtmpPublishUrl = "rtmp://127.0.0.1:1935/live";

        /** 流媒体 HTTP 播放根地址，如 SRS 的 HTTP 服务 http://127.0.0.1:8080 */
        private String httpPlayBaseUrl = "http://127.0.0.1:8080";

        private String appName = "live";

        private String streamNamePrefix = "pv_dev_";

        /** webrtc:// 的主机名；空则从 http-play-base-url 解析 */
        private String webrtcHost = "";
    }

    @Data
    public static class Distribution {

        /**
         * 应用启动后若存在正在预览的设备，是否自动调用分发启动逻辑；默认 false，由界面手动启动。
         */
        private boolean autoStart = false;

        /**
         * 逻辑分发节点数量（Demo：最小连接数优先调度）。
         */
        private int nodeCount = 3;

        /**
         * 单节点最大并发订阅会话数（超限则触发横向调度或返回繁忙）。
         */
        private int maxConnectionsPerNode = 500;

        /** ABR 下限（kbps） */
        private int abrMinKbps = 2000;

        /** ABR 上限（kbps），默认与 default-bitrate 对齐可由 yaml 覆盖 */
        private int abrMaxKbps = 8192;

        /** 管理员切换到固定码率时的默认建议值（kbps） */
        private int defaultFixedKbps = 6144;

        /** 带宽估算附加开销（协议封装等） */
        private double bandwidthOverheadFactor = 1.08;

        /**
         * ABR 参照可用网络带宽（Mbps）：由本系统统计的上一周期估算出口 Mbps 相对该值得到占用率，
         * 超过 {@link #abrCongestionUtilization} 则下调输出码率，低于 {@link #abrRecoveryUtilization} 则逐步上调。
         */
        private double abrReferenceNetworkMbps = 100.0;

        /** 平滑后占用率 ≥ 该阈值视为网络偏紧，下调 ABR（0~1） */
        private double abrCongestionUtilization = 0.78;

        /** 平滑后占用率 ≤ 该阈值视为网络偏松，上调 ABR（0~1） */
        private double abrRecoveryUtilization = 0.42;

        /** 判定偏松时，每周期上调码率（kbps） */
        private int abrAdjustUpStepKbps = 256;

        /** 判定偏紧时，每周期下调码率（kbps） */
        private int abrAdjustDownStepKbps = 512;

        /**
         * 可选：每个节点对外 Base URL（与 SRS 反代一致）；长度不足 nodeCount 时剩余节点回退到 public-base-url。
         */
        private List<String> nodePublicBaseUrls = new ArrayList<>();

        /** 分发指标刷新间隔（毫秒），与 {@link StreamDistributionMetricsScheduler} 对应 */
        private long metricsIntervalMs = 2000;
    }
}
