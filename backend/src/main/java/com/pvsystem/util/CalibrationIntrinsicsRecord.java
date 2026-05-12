package com.pvsystem.util;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 从 {@code normalized_params_json} 解析的内参与 Brown-Conrady 畸变系数（与校验器输出一致）。
 */
public final class CalibrationIntrinsicsRecord {

    private final double fx;
    private final double fy;
    private final double cx;
    private final double cy;
    private final double k1;
    private final double k2;
    private final double k3;
    private final double p1;
    private final double p2;
    private final Integer imageWidth;
    private final Integer imageHeight;

    private CalibrationIntrinsicsRecord(double fx, double fy, double cx, double cy,
                                        double k1, double k2, double k3, double p1, double p2,
                                        Integer imageWidth, Integer imageHeight) {
        this.fx = fx;
        this.fy = fy;
        this.cx = cx;
        this.cy = cy;
        this.k1 = k1;
        this.k2 = k2;
        this.k3 = k3;
        this.p1 = p1;
        this.p2 = p2;
        this.imageWidth = imageWidth;
        this.imageHeight = imageHeight;
    }

    public static CalibrationIntrinsicsRecord fromNormalizedJson(JsonNode n) {
        if (n == null || n.isNull()) {
            throw new IllegalArgumentException("标定 JSON 为空");
        }
        double fx = req(n, "fx");
        double fy = req(n, "fy");
        double cx = req(n, "cx");
        double cy = req(n, "cy");
        double k1 = req(n, "k1");
        double k2 = req(n, "k2");
        double k3 = n.has("k3") && !n.get("k3").isNull() ? n.get("k3").asDouble() : 0.0;
        double p1 = req(n, "p1");
        double p2 = req(n, "p2");
        Integer iw = n.has("image_width") && n.get("image_width").canConvertToInt() ? n.get("image_width").asInt() : null;
        Integer ih = n.has("image_height") && n.get("image_height").canConvertToInt() ? n.get("image_height").asInt() : null;
        return new CalibrationIntrinsicsRecord(fx, fy, cx, cy, k1, k2, k3, p1, p2, iw, ih);
    }

    private static double req(JsonNode n, String field) {
        if (!n.has(field) || n.get(field).isNull()) {
            throw new IllegalArgumentException("标定 JSON 缺少字段: " + field);
        }
        return n.get(field).asDouble();
    }

    public double fx() {
        return fx;
    }

    public double fy() {
        return fy;
    }

    public double cx() {
        return cx;
    }

    public double cy() {
        return cy;
    }

    public double k1() {
        return k1;
    }

    public double k2() {
        return k2;
    }

    public double k3() {
        return k3;
    }

    public double p1() {
        return p1;
    }

    public double p2() {
        return p2;
    }

    public Integer imageWidth() {
        return imageWidth;
    }

    public Integer imageHeight() {
        return imageHeight;
    }

    /**
     * 理想归一化点 (x,y) → 畸变归一化 (xd,yd)；再乘 fx,fy,cx,cy 得源像素坐标。
     */
    public static void distortNormalized(double x, double y,
                                         double k1, double k2, double k3, double p1, double p2,
                                         double[] outXdYd) {
        double r2 = x * x + y * y;
        double r4 = r2 * r2;
        double r6 = r4 * r2;
        double radial = 1.0 + k1 * r2 + k2 * r4 + k3 * r6;
        double xd = x * radial + 2.0 * p1 * x * y + p2 * (r2 + 2.0 * x * x);
        double yd = y * radial + p1 * (r2 + 2.0 * y * y) + 2.0 * p2 * x * y;
        outXdYd[0] = xd;
        outXdYd[1] = yd;
    }
}
