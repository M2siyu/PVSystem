package com.pvsystem.service.impl;

import com.pvsystem.config.PvVideoProperties;
import com.pvsystem.dto.CoordinateMappingDTO;
import com.pvsystem.dto.WorldCoordinateDTO;
import com.pvsystem.entity.FusionPlan;
import com.pvsystem.service.CoordinateQueryService;
import com.pvsystem.service.FusionPlanService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 融合点坐标查询（RX-FR2.4）；鉴权与激活方案校验在控制器完成。
 */
@Service
public class CoordinateQueryServiceImpl implements CoordinateQueryService {

    private static final Pattern SIZE_PATTERN = Pattern.compile("(\\d+)\\s*[xX×]\\s*(\\d+)");

    private final FusionPlanService fusionPlanService;
    private final PvVideoProperties videoProperties;

    @Value("${pv.fusion.coordinate-precision:5}")
    private double coordinatePrecisionMm;

    public CoordinateQueryServiceImpl(FusionPlanService fusionPlanService,
                                      PvVideoProperties videoProperties) {
        this.fusionPlanService = fusionPlanService;
        this.videoProperties = videoProperties;
    }

    @Override
    public CoordinateMappingDTO buildCoordinateMapping(FusionPlan activePlan) {
        Long configId = activePlan.getId();
        int[] wh = parseMaskSize(activePlan.getMaskImageSize(), 3840, 2160);
        int w = wh[0];
        int h = wh[1];

        CoordinateMappingDTO dto = new CoordinateMappingDTO();
        dto.setConfigId(configId);
        dto.setPlanName(activePlan.getPlanName());
        dto.setMaskImageFormat(activePlan.getMaskImageFormat() != null ? activePlan.getMaskImageFormat() : "PNG灰度");
        dto.setMaskImageUrl(buildPublicMaskUrl(configId));
        dto.setCoordinatePrecision(coordinatePrecisionMm);
        dto.setWorldCoordinateUnit("mm");
        dto.setCameraPlaneWidthPixels(w);
        dto.setCameraPlaneHeightPixels(h);

        dto.setMappingMode("DEMO");
        dto.setHomographyRowMajor(null);
        dto.setReferencePlaneZMm(50.0);
        dto.setControlPointCount(0);
        dto.setMillimetersPerPixel(coordinatePrecisionMm);
        CoordinateMappingDTO.WorldCameraMapping mapping = new CoordinateMappingDTO.WorldCameraMapping();
        mapping.setWorldX(100.0);
        mapping.setWorldY(200.0);
        mapping.setWorldZ(50.0);
        mapping.setCameraX(w / 2.0);
        mapping.setCameraY(h / 2.0);
        mapping.setCameraZ(0.0);
        dto.setWorldCameraMapping(mapping);
        return dto;
    }

    @Override
    public WorldCoordinateDTO queryWorldFromPixel(FusionPlan activePlan, double pixelX, double pixelY) {
        int[] wh = parseMaskSize(activePlan.getMaskImageSize(), 3840, 2160);
        int w = wh[0];
        int h = wh[1];
        double cx = w / 2.0;
        double cy = h / 2.0;
        double refZ = 50.0;
        double anchorWx = 100.0;
        double anchorWy = 200.0;
        double mpp = coordinatePrecisionMm;
        double worldX = (pixelX - cx) * mpp + anchorWx;
        double worldY = (pixelY - cy) * mpp + anchorWy;
        return WorldCoordinateDTO.builder()
                .configId(activePlan.getId())
                .pixelX(pixelX)
                .pixelY(pixelY)
                .worldXMm(worldX)
                .worldYMm(worldY)
                .worldZMm(refZ)
                .worldCoordinateUnit("mm")
                .build();
    }

    @Override
    public String getPublicMaskImageUrl(Long configId) {
        FusionPlan plan = fusionPlanService.getFusionPlanById(configId);
        if (plan == null) {
            return null;
        }
        return buildPublicMaskUrl(configId);
    }

    private String buildPublicMaskUrl(Long configId) {
        String base = videoProperties.getPublicBaseUrl() != null
                ? videoProperties.getPublicBaseUrl().trim()
                : "http://localhost:8080";
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/api/v1/fusion/point/" + configId + "/mask.png";
    }

    private static int[] parseMaskSize(String maskImageSize, int defaultW, int defaultH) {
        if (maskImageSize == null || maskImageSize.isBlank()) {
            return new int[]{defaultW, defaultH};
        }
        Matcher m = SIZE_PATTERN.matcher(maskImageSize.trim());
        if (m.find()) {
            int w = Math.min(3840, Math.max(64, Integer.parseInt(m.group(1))));
            int h = Math.min(2160, Math.max(64, Integer.parseInt(m.group(2))));
            return new int[]{w, h};
        }
        return new int[]{defaultW, defaultH};
    }
}
