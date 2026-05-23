package com.pvsystem.dto;

import lombok.Data;

@Data
public class FusionStitchByPlanDTO {

    private Long planId;

    /**
     * 左路画面从右侧裁掉的像素（偶数、≥0），增大则接缝整体右移，可减轻与右路重复叠景。
     */
    private Integer leftTrimPixels;

    /**
     * 右路画面从左侧裁掉的像素（偶数、≥0），增大则右路内容左移，可消除接缝处「双影」。
     */
    private Integer rightTrimPixels;

    /**
     * 羽化融合带宽度（像素，偶数）；null 或未传时由后端按画面宽度自动估算。
     */
    private Integer overlapPixels;

    /**
     * 仅对左路做绕画面中心的小角度旋转（度），与右路旋转独立，用于轻微「摆正」左画面。
     */
    private Double leftRotateDegrees;

    /**
     * 仅对右路做绕画面中心的小角度旋转（度），正值一般为逆时针，用于轻微「摆正」画面。
     */
    private Double rightRotateDegrees;
}
