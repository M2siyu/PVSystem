package com.pvsystem.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pvsystem.dto.DistortionRemapArtifacts;
import com.pvsystem.entity.CameraCalibration;
import com.pvsystem.entity.VideoDevice;
import com.pvsystem.repository.CameraCalibrationRepository;
import com.pvsystem.util.BrownConradyRemapGenerator;
import com.pvsystem.util.CalibrationIntrinsicsRecord;
import com.pvsystem.util.VideoResolutionUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;

/**
 * RX-FR1.2：在 FFmpeg 链路中生成 Brown-Conrady（径向+切向）remap 坐标图。
 */
@Service
public class DistortionRemapSupport {

    private static final Logger log = LoggerFactory.getLogger(DistortionRemapSupport.class);

    private final CameraCalibrationRepository calibrationRepository;
    private final ObjectMapper objectMapper;

    public DistortionRemapSupport(CameraCalibrationRepository calibrationRepository, ObjectMapper objectMapper) {
        this.calibrationRepository = calibrationRepository;
        this.objectMapper = objectMapper;
    }

    /**
     * @param videoWidth  当前视频流宽（与 remap 尺寸一致）
     * @param videoHeight 当前视频流高
     */
    public Optional<DistortionRemapArtifacts> tryPrepareUndistortMaps(VideoDevice device, int videoWidth, int videoHeight) {
        if (device == null || device.getId() == null) {
            return Optional.empty();
        }
        if (videoWidth <= 1 || videoHeight <= 1) {
            return Optional.empty();
        }
        Optional<CameraCalibration> opt = calibrationRepository.findByDeviceId(device.getId());
        if (opt.isEmpty() || !opt.get().isValidationOk()) {
            return Optional.empty();
        }
        String json = opt.get().getNormalizedParamsJson();
        if (json == null || json.isBlank()) {
            return Optional.empty();
        }
        try {
            JsonNode node = objectMapper.readTree(json);
            CalibrationIntrinsicsRecord p = CalibrationIntrinsicsRecord.fromNormalizedJson(node);
            Integer cw = p.imageWidth();
            Integer ch = p.imageHeight();
            if (cw != null && ch != null && (cw != videoWidth || ch != videoHeight)) {
                log.warn("[RX-FR1.2][deviceId={}] 标定 image_width/height 与当前流分辨率不一致 ({}x{} vs {}x{})，按流分辨率生成 remap（几何略有偏差风险）",
                        device.getId(), cw, ch, videoWidth, videoHeight);
            }
            Path work = Files.createTempDirectory("pv-undistort-" + device.getId() + "-");
            Path mx = work.resolve("mapx.gray16le");
            Path my = work.resolve("mapy.gray16le");
            BrownConradyRemapGenerator.writeGray16LeMapFiles(mx, my, videoWidth, videoHeight, p);
            return Optional.of(new DistortionRemapArtifacts(work, mx, my, videoWidth, videoHeight));
        } catch (Exception e) {
            log.warn("[RX-FR1.2][deviceId={}] 无法生成畸变 remap: {}", device.getId(), e.toString());
            return Optional.empty();
        }
    }

    /**
     * 解析设备分辨率字段；失败时返回 0,0。
     */
    public static int[] resolvePreferredVideoSize(VideoDevice device, int probedWidth, int probedHeight) {
        if (probedWidth > 0 && probedHeight > 0) {
            return new int[]{probedWidth, probedHeight};
        }
        int[] fromField = VideoResolutionUtil.tryParseWxH(device != null ? device.getResolution() : null);
        if (fromField != null) {
            return fromField;
        }
        return new int[]{0, 0};
    }

    public static void appendLoopingRawMapInputs(java.util.List<String> cmd, Path mapFile, int width, int height, int framerate) {
        cmd.add("-stream_loop");
        cmd.add("-1");
        cmd.add("-f");
        cmd.add("rawvideo");
        cmd.add("-pixel_format");
        cmd.add("gray16le");
        cmd.add("-video_size");
        cmd.add(width + "x" + height);
        cmd.add("-framerate");
        cmd.add(String.valueOf(Math.max(1, framerate)));
        cmd.add("-i");
        cmd.add(mapFile.toAbsolutePath().toString());
    }

    /**
     * FFmpeg remap：第 1 路为畸变源视频，第 2、3 路为 gray16le 坐标图（与 {@link #appendLoopingRawMapInputs} 追加顺序一致：先源再 mapX 再 mapY）。
     */
    public static String remapFilterThreeInputs(int srcVideoInputIndex, int mapXInputIndex, int mapYInputIndex, String remapOutLabel) {
        return String.format(Locale.ROOT, "[%d:v][%d:v][%d:v]remap[%s]",
                srcVideoInputIndex, mapXInputIndex, mapYInputIndex, remapOutLabel);
    }
}
