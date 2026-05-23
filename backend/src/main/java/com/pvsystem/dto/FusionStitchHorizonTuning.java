package com.pvsystem.dto;

import com.pvsystem.config.PvVideoProperties;

import java.util.Locale;

/**
 * 双路同层横拼（羽化接缝）时的几何微调：裁切重叠区、调整羽化带宽、左/右路小幅旋转以拉水平。
 * 请求体字段与 {@link PvVideoProperties.FusionStitch} 默认值合并后传入 FFmpeg 构建。
 */
public final class FusionStitchHorizonTuning {

    private final int leftTrimPixels;
    private final int rightTrimPixels;
    /** null 表示按两路缩略宽度自动估算 */
    private final Integer overlapPixels;
    private final double leftRotateDegrees;
    private final double rightRotateDegrees;

    public FusionStitchHorizonTuning(int leftTrimPixels,
                                     int rightTrimPixels,
                                     Integer overlapPixels,
                                     double leftRotateDegrees,
                                     double rightRotateDegrees) {
        this.leftTrimPixels = leftTrimPixels;
        this.rightTrimPixels = rightTrimPixels;
        this.overlapPixels = overlapPixels;
        this.leftRotateDegrees = leftRotateDegrees;
        this.rightRotateDegrees = rightRotateDegrees;
    }

    public int getLeftTrimPixels() {
        return leftTrimPixels;
    }

    public int getRightTrimPixels() {
        return rightTrimPixels;
    }

    public Integer getOverlapPixels() {
        return overlapPixels;
    }

    public double getLeftRotateDegrees() {
        return leftRotateDegrees;
    }

    public double getRightRotateDegrees() {
        return rightRotateDegrees;
    }

    public static FusionStitchHorizonTuning merge(FusionStitchByPlanDTO dto, PvVideoProperties props) {
        PvVideoProperties.FusionStitch fs = props != null && props.getFusionStitch() != null
                ? props.getFusionStitch()
                : new PvVideoProperties.FusionStitch();
        int maxTrim = Math.max(0, fs.getMaxTrimPixels());
        double maxRot = Math.max(0.1, fs.getMaxAbsRotateDegrees());

        int lt = fs.getDefaultLeftTrimPixels();
        int rt = fs.getDefaultRightTrimPixels();
        Integer ov = fs.getDefaultOverlapPixels();
        double leftRot = fs.getDefaultLeftRotateDegrees();
        double rightRot = fs.getDefaultRightRotateDegrees();
        if (dto != null) {
            if (dto.getLeftTrimPixels() != null) {
                lt = dto.getLeftTrimPixels();
            }
            if (dto.getRightTrimPixels() != null) {
                rt = dto.getRightTrimPixels();
            }
            if (dto.getOverlapPixels() != null) {
                ov = dto.getOverlapPixels();
            }
            if (dto.getLeftRotateDegrees() != null) {
                leftRot = dto.getLeftRotateDegrees();
            }
            if (dto.getRightRotateDegrees() != null) {
                rightRot = dto.getRightRotateDegrees();
            }
        }
        lt = evenNonNegative(Math.min(Math.max(0, lt), maxTrim));
        rt = evenNonNegative(Math.min(Math.max(0, rt), maxTrim));
        if (ov != null) {
            ov = evenNonNegative(ov);
            if (ov < 8) {
                ov = 8;
            }
        }
        leftRot = sanitizeAndClampRotate(leftRot, maxRot);
        rightRot = sanitizeAndClampRotate(rightRot, maxRot);
        return new FusionStitchHorizonTuning(lt, rt, ov, leftRot, rightRot);
    }

    private static double sanitizeAndClampRotate(double rot, double maxRot) {
        if (Double.isNaN(rot) || Double.isInfinite(rot)) {
            rot = 0.0;
        }
        rot = Math.max(-maxRot, Math.min(maxRot, rot));
        return Math.round(rot * 1000.0) / 1000.0;
    }

    private static int evenNonNegative(int x) {
        if (x <= 0) {
            return 0;
        }
        return (x / 2) * 2;
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT,
                "FusionStitchHorizonTuning{leftTrim=%d,rightTrim=%d,overlap=%s,leftRotateDeg=%s,rightRotateDeg=%s}",
                leftTrimPixels, rightTrimPixels,
                overlapPixels == null ? "auto" : String.valueOf(overlapPixels),
                Double.toString(leftRotateDegrees),
                Double.toString(rightRotateDegrees));
    }
}
