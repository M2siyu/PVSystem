package com.pvsystem.service;

import com.pvsystem.dto.FusionPanoramaSessionDTO;
import com.pvsystem.dto.FusionStitchHorizonTuning;
import com.pvsystem.dto.PreviewSessionDTO;
import com.pvsystem.entity.FusionPlan;
import com.pvsystem.entity.VideoDevice;

import java.util.List;

/**
 * 多路经 RX-FR1.2 校正后的实时流拼接为 HLS（FFmpeg）：每份融合方案独立输出目录 {@code fusion-plan-{方案ID}}，可多路同时运行。
 */
public interface FusionStitchPreviewService {

    /**
     * @param plan              融合方案（须已持久化并具有 ID，输出目录为 fusion-plan-方案ID）
     * @param devicesInOrder    参与拼接的摄像机，顺序与方案中健康路顺序一致，至少 2 路且 ID 互不相同
     * @param horizonTuning     双路同层横拼时的裁切/羽化/右路旋转；非该布局时忽略
     */
    PreviewSessionDTO startFusionStitch(FusionPlan plan, List<VideoDevice> devicesInOrder, FusionStitchHorizonTuning horizonTuning);

    /** 停止全部方案的融合拼接进程 */
    void stopFusionStitch();

    /** 停止指定方案 ID 的融合拼接（不影响其它方案） */
    void stopFusionStitch(Long fusionPlanId);

    /** 指定方案下融合拼接是否已成功输出 HLS */
    PreviewSessionDTO getFusionStitchStatus(Long fusionPlanId);

    /** 当前可对外分发的全景会话列表（已成功出流的方案） */
    List<FusionPanoramaSessionDTO> listRunningFusionPanoramas();
}
