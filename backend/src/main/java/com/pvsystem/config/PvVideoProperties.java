package com.pvsystem.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * 视频接入与预览相关配置：依赖本机 FFmpeg/ffprobe；设备预览默认经 FFmpeg 推流至 ZLM（{@link #mediaServer}）。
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
     * HLS 播放列表保留段数（与 delete_segments 配合；过小易导致播放器追 live 时请求已删切片）。
     */
    private int hlsListSize = 20;

    /**
     * 视频流分发（多协议、负载均衡、ABR）演示参数；生产对接 SRS/ZLM 等仍以流媒体集群为准。
     */
    private Distribution distribution = new Distribution();

    /**
     * 设备预览：FFmpeg → RTMP → ZLMediaKit，由 ZLM 输出 HLS / HTTP-FLV / WebRTC（与 application.yml 默认一致）。
     */
    private MediaServer mediaServer = new MediaServer();

    /**
     * 双路同层横拼（羽化）默认几何参数；前端请求字段可覆盖。
     */
    private FusionStitch fusionStitch = new FusionStitch();

    @Data
    public static class FusionStitch {

        private int defaultLeftTrimPixels = 0;

        private int defaultRightTrimPixels = 0;

        /** null：羽化带宽由后端按缩略宽度自动估算 */
        private Integer defaultOverlapPixels = null;

        private double defaultLeftRotateDegrees = 0.0;

        private double defaultRightRotateDegrees = 0.0;

        /** 单侧裁切上限（像素），防止误配导致 FFmpeg crop 失败 */
        private int maxTrimPixels = 800;

        /** 左/右路旋转角绝对值上限（度）；与前端滑块一致，可在 yml 覆盖 */
        private double maxAbsRotateDegrees = 15.0;

        /**
         * 融合拼接目标帧率 = 各路探测下限减去该余量，减轻「元数据帧率高于实际送帧」时 fps 滤镜重复帧、单路似停住。
         */
        private int outputFpsSafetyMargin = 8;

        /**
         * 拼接输出帧率上限（与各路下限取 min）；实时多路解码+滤镜建议 16～20。
         */
        private int maxFusionOutputFps = 18;

        /**
         * 畸变 remap 的 raw map 输入帧率：max(该路探测帧率, 拼接输出帧率 + 本值)，替代全局 max(各路)，减轻 map 与视频节拍错位。
         */
        private int remapMapFpsHeadroom = 3;

        /**
         * 融合 FFmpeg {@code -filter_complex_threads}。多路 RTSP 下大于 1 时可能与 hstack 内部 slice 并行叠加，
         * 解码线程争抢更明显，表现为「总有一路像停住且不一定是同一路」；默认 1 求稳。
         */
        private int filterComplexThreads = 1;

        /**
         * 横/竖/宫格拼接前，对每路 {@code sf*} 先做与输出一致的 fps 锁帧（与双路羽化 fthL/fthR 同理），
         * 避免 hstack/vstack 长期等待慢一路导致「某一路停住、交替掉队」。
         */
        private boolean perBranchFpsBeforeStack = true;

        /**
         * 每路 {@code -i} 前的 {@code -thread_queue_size}；过大易多路时间轴错位，过小易丢包；融合默认 2048。
         */
        private int inputThreadQueueSize = 2048;

        /**
         * RTSP 输入 {@code -max_delay}（微秒）；0 表示不写该参数。限制单路缓冲过长拖慢整幅拼接。
         */
        private int rtspMaxDelayUs = 500_000;

        /** 每路输入 {@code -probesize}（字节）；≤0 不写。 */
        private long inputProbesize = 5_000_000L;

        /** 每路输入 {@code -analyzeduration}（微秒）；≤0 不写。 */
        private long inputAnalyzedurationUs = 3_000_000L;

        /** 自动羽化带宽下限（像素，偶数）；与 eff 宽度、{@link #autoOverlapWidthDivisor} 共同决定重叠区宽度 */
        private int autoOverlapMinPixels = 12;

        /** 自动羽化带宽上限（像素） */
        private int autoOverlapMaxPixels = 64;

        /** 自动羽化：min(路宽)/本除数，再夹在 min～max 之间；略收窄可减轻接缝双影 */
        private int autoOverlapWidthDivisor = 14;

        /**
         * 羽化带内线性混合区间起点（0～1，相对重叠区宽度 W）。外侧 [0,low) 仅用左路、
         * (high,1] 仅用右路，仅中间 (low,high) 线性过渡，减轻几何略偏时的中心重影。
         */
        private double featherBlendPlateauLow = 0.35;

        /** 羽化带内线性混合区间终点（须大于 {@link #featherBlendPlateauLow}） */
        private double featherBlendPlateauHigh = 0.65;
    }

    @Data
    public static class MediaServer {

        private boolean enabled = true;

        /** 例如 rtmp://127.0.0.1:19355/live（宿主机访问 compose 映射的 ZLM），流名称由前缀+设备 ID 拼接 */
        private String rtmpPublishUrl = "rtmp://127.0.0.1:19355/live";

        /** ZLM HTTP 播放根（本机 compose 映射常为 http://127.0.0.1:18080） */
        private String httpPlayBaseUrl = "http://127.0.0.1:18080";

        /**
         * 后端进程轮询 ZLM 是否已生成 HLS 时使用的 HTTP 根；空则与 {@link #httpPlayBaseUrl} 相同。
         * Docker 内 Spring 访问 ZLM 应使用 {@code http://zlm}（容器 80 端口），浏览器播放地址仍用 {@code http-play-base-url}（宿主机:18080）。
         */
        private String httpPlayPollBaseUrl = "";

        private String appName = "live";

        private String streamNamePrefix = "pv_dev_";

        /** webrtc:// 的主机名；空则从 http-play-base-url 解析 */
        private String webrtcHost = "";

        /**
         * 第三方 RTSP 拉流根地址（不含路径），如 rtsp://192.168.1.10:554 。
         * 空则从 http-play-base-url 取主机名并假定 RTSP 端口 554（与 compose 映射一致）。
         */
        private String rtspPlayBaseUrl = "";

        /**
         * 为 true 时：若 {@link #httpPlayBaseUrl} 的主机为 localhost/127.0.0.1 且未单独配置有效的 {@link #rtspPlayBaseUrl}，
         * 则返回给客户端的 HLS/FLV/RTSP/WebRTC 地址中的主机优先替换为本机首个私网 IPv4（见 {@link com.pvsystem.util.LanIpv4Resolver}）。
         * 默认 true 便于内网部署；全栈 Docker 请在 application-docker.yml 中关闭并改用 {@code PV_LAN_HOST} / {@code PV_ZLM_HTTP_BASE}。
         */
        private boolean autoResolveLanPlayHost = true;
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
