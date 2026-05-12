package com.pvsystem.dto;

import lombok.Data;

/**
 * 融合点坐标查询DTO
 * 对应RX-FR2.4 融合点坐标查询
 */
@Data
public class CoordinateMappingDTO {

    private Long configId;

    /** DEMO：演示固定锚点与均匀毫米/像素比例 */
    private String mappingMode;

    /** 行优先 3×3 单应矩阵（预留；当前为 DEMO 模式时为 null） */
    private java.util.List<Double> homographyRowMajor;

    /** 世界点输出的统一 Z（毫米） */
    private Double referencePlaneZMm;

    /** 控制点数量（DEMO 模式下为 0） */
    private Integer controlPointCount;

    /** 当前激活方案名称（与 config_id 对应） */
    private String planName;

    /** Mask：PNG 灰度，与融合方案配置一致 */
    private String maskImageFormat;

    /** 对外可访问的完整 Mask URL（调用方系统直接拉取或下发渲染侧） */
    private String maskImageUrl;

    /** 坐标数值精度（毫米，与 pv.fusion.coordinate-precision 一致） */
    private Double coordinatePrecision;

    /** 世界坐标单位 */
    private String worldCoordinateUnit;

    /** 相机成像平面宽（像素，源于方案 mask 尺寸） */
    private Integer cameraPlaneWidthPixels;

    /** 相机成像平面高（像素） */
    private Integer cameraPlaneHeightPixels;

    /** 单像素对应物理尺度（毫米/像素，Demo 均匀映射） */
    private Double millimetersPerPixel;

    private WorldCameraMapping worldCameraMapping;

    @Data
    public static class WorldCameraMapping {
        /** 参考世界坐标锚点（毫米） */
        private Double worldX;
        private Double worldY;
        private Double worldZ;
        /** 锚点在相机像素坐标系下的位置（原点左上，x 向右，y 向下） */
        private Double cameraX;
        private Double cameraY;
        private Double cameraZ;
    }
}
