package com.pvsystem.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pvsystem.dto.CalibrationValidationResult;
import com.pvsystem.service.CalibrationParameterValidationService;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 支持 OpenCV 风格 YAML/JSON：camera_matrix + distortion_coefficients，
 * 或扁平字段 fx/fy/cx/cy、k1/k2/k3/p1/p2。
 */
@Service
public class CalibrationParameterValidationServiceImpl implements CalibrationParameterValidationService {

    private static final double FX_MIN = 10;
    private static final double FX_MAX = 50000;
    private static final double DIST_K_MAX = 8;
    private static final double DIST_P_MAX = 2;

    private final ObjectMapper objectMapper;

    public CalibrationParameterValidationServiceImpl(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public CalibrationValidationResult validate(String rawContent, String originalName) {
        if (rawContent == null || rawContent.isBlank()) {
            return fail("文件内容为空");
        }
        String text = rawContent.replace("\uFEFF", "").trim();
        String lowerName = originalName != null ? originalName.toLowerCase(Locale.ROOT) : "";

        Map<String, Object> root;
        try {
            root = parseRoot(text, lowerName);
        } catch (Exception e) {
            return fail("无法解析为结构化标定数据: " + e.getMessage());
        }
        if (root == null || root.isEmpty()) {
            return fail("解析结果为空，请检查 YAML/JSON 格式");
        }

        try {
            NormalizedParams n = extractAndCheck(root);
            String json = objectMapper.writeValueAsString(n.toMap());
            return new CalibrationValidationResult(true, "OK", json);
        } catch (IllegalArgumentException ex) {
            return fail(ex.getMessage());
        } catch (JsonProcessingException e) {
            return fail("序列化规范化参数失败: " + e.getMessage());
        }
    }

    private static CalibrationValidationResult fail(String msg) {
        return new CalibrationValidationResult(false, msg, null);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseRoot(String text, String lowerName) {
        if (lowerName.endsWith(".yaml") || lowerName.endsWith(".yml")) {
            Yaml yaml = new Yaml();
            Object o = yaml.load(text);
            if (!(o instanceof Map)) {
                throw new IllegalArgumentException("YAML 根节点须为对象（mapping）");
            }
            return (Map<String, Object>) o;
        }
        if (lowerName.endsWith(".json") || lowerName.endsWith(".txt")) {
            try {
                return objectMapper.readValue(text, Map.class);
            } catch (Exception e) {
                return tryYamlFallback(text, e);
            }
        }
        if (lowerName.endsWith(".xml")) {
            try {
                return objectMapper.readValue(text, Map.class);
            } catch (Exception e) {
                throw new IllegalArgumentException("演示版不支持复杂 XML，请将标定导出为 JSON 或 YAML");
            }
        }
        return tryAutoDetect(text);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> tryAutoDetect(String text) {
        String t = text.stripLeading();
        if (t.startsWith("{")) {
            try {
                return objectMapper.readValue(text, Map.class);
            } catch (Exception e) {
                return tryYamlFallback(text, e);
            }
        }
        Yaml yaml = new Yaml();
        Object o = yaml.load(text);
        if (!(o instanceof Map)) {
            throw new IllegalArgumentException("无法识别格式，请使用 JSON 或 YAML");
        }
        return (Map<String, Object>) o;
    }

    private Map<String, Object> tryYamlFallback(String text, Exception jsonErr) {
        try {
            Yaml yaml = new Yaml();
            Object o = yaml.load(text);
            if (o instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> m = (Map<String, Object>) o;
                return m;
            }
        } catch (Exception ignored) {
            // fall through
        }
        throw new IllegalArgumentException(jsonErr.getMessage());
    }

    private NormalizedParams extractAndCheck(Map<String, Object> root) {
        Double fx = getDouble(root, "fx");
        Double fy = getDouble(root, "fy");
        Double cx = getDouble(root, "cx");
        Double cy = getDouble(root, "cy");

        Object cm = root.get("camera_matrix");
        if (cm instanceof List) {
            double[][] m = toMatrix3((List<?>) cm);
            if (m != null) {
                if (fx == null) {
                    fx = m[0][0];
                }
                if (fy == null) {
                    fy = m[1][1];
                }
                if (cx == null) {
                    cx = m[0][2];
                }
                if (cy == null) {
                    cy = m[1][2];
                }
            }
        }

        if (fx == null || fy == null || cx == null || cy == null) {
            throw new IllegalArgumentException("缺少内参：须提供 camera_matrix 3×3 或 fx/fy/cx/cy");
        }
        range(fx, FX_MIN, FX_MAX, "fx");
        range(fy, FX_MIN, FX_MAX, "fy");
        range(cx, 0, 50000, "cx");
        range(cy, 0, 50000, "cy");

        Double k1 = getDouble(root, "k1");
        Double k2 = getDouble(root, "k2");
        Double k3 = getDouble(root, "k3");
        Double p1 = getDouble(root, "p1");
        Double p2 = getDouble(root, "p2");

        Object dc = root.get("distortion_coefficients");
        if (dc == null) {
            dc = root.get("dist_coeff");
        }
        if (dc instanceof List) {
            List<Double> coeffs = toDoubleList((List<?>) dc);
            if (coeffs.size() >= 5) {
                if (k1 == null) {
                    k1 = coeffs.get(0);
                }
                if (k2 == null) {
                    k2 = coeffs.get(1);
                }
                if (p1 == null) {
                    p1 = coeffs.get(2);
                }
                if (p2 == null) {
                    p2 = coeffs.get(3);
                }
                if (k3 == null) {
                    k3 = coeffs.get(4);
                }
            } else if (coeffs.size() >= 4) {
                if (k1 == null) {
                    k1 = coeffs.get(0);
                }
                if (k2 == null) {
                    k2 = coeffs.get(1);
                }
                if (p1 == null) {
                    p1 = coeffs.get(2);
                }
                if (p2 == null) {
                    p2 = coeffs.get(3);
                }
            }
        }

        if (k1 == null || k2 == null || p1 == null || p2 == null) {
            throw new IllegalArgumentException("缺少畸变系数：须提供 distortion_coefficients（≥4 元）或 k1/k2/p1/p2");
        }
        if (k3 == null) {
            k3 = 0.0;
        }

        range(k1, -DIST_K_MAX, DIST_K_MAX, "k1（径向）");
        range(k2, -DIST_K_MAX, DIST_K_MAX, "k2（径向）");
        range(k3, -DIST_K_MAX, DIST_K_MAX, "k3（径向）");
        range(p1, -DIST_P_MAX, DIST_P_MAX, "p1（切向）");
        range(p2, -DIST_P_MAX, DIST_P_MAX, "p2（切向）");

        Integer iw = getInt(root, "image_width");
        Integer ih = getInt(root, "image_height");
        if (iw != null) {
            range(iw, 32, 16384, "image_width");
        }
        if (ih != null) {
            range(ih, 32, 16384, "image_height");
        }

        return new NormalizedParams(fx, fy, cx, cy, k1, k2, k3, p1, p2, iw, ih);
    }

    private static double[][] toMatrix3(List<?> rows) {
        if (rows.size() < 3) {
            return null;
        }
        double[][] m = new double[3][3];
        for (int i = 0; i < 3; i++) {
            Object row = rows.get(i);
            if (!(row instanceof List)) {
                return null;
            }
            List<?> r = (List<?>) row;
            if (r.size() < 3) {
                return null;
            }
            for (int j = 0; j < 3; j++) {
                m[i][j] = toDouble(r.get(j));
            }
        }
        return m;
    }

    private static List<Double> toDoubleList(List<?> list) {
        List<Double> out = new ArrayList<>();
        for (Object o : list) {
            out.add(toDouble(o));
        }
        return out;
    }

    private static Double getDouble(Map<String, Object> map, String key) {
        if (!map.containsKey(key)) {
            return null;
        }
        try {
            return toDouble(map.get(key));
        } catch (Exception e) {
            throw new IllegalArgumentException("字段 " + key + " 不是有效数值");
        }
    }

    private static Integer getInt(Map<String, Object> map, String key) {
        if (!map.containsKey(key)) {
            return null;
        }
        Object v = map.get(key);
        if (v instanceof Number) {
            return ((Number) v).intValue();
        }
        throw new IllegalArgumentException("字段 " + key + " 不是有效整数");
    }

    private static double toDouble(Object v) {
        if (v instanceof Number) {
            return ((Number) v).doubleValue();
        }
        if (v instanceof String) {
            return Double.parseDouble(((String) v).trim());
        }
        throw new IllegalArgumentException("非数值类型");
    }

    private static void range(double v, double min, double max, String label) {
        if (Double.isNaN(v) || Double.isInfinite(v) || v < min || v > max) {
            throw new IllegalArgumentException(label + " 超出合理范围 [" + min + ", " + max + "]，当前值=" + v);
        }
    }

    private static void range(int v, int min, int max, String label) {
        if (v < min || v > max) {
            throw new IllegalArgumentException(label + " 超出合理范围 [" + min + ", " + max + "]");
        }
    }

    private static final class NormalizedParams {
        final double fx;
        final double fy;
        final double cx;
        final double cy;
        final double k1;
        final double k2;
        final double k3;
        final double p1;
        final double p2;
        final Integer imageWidth;
        final Integer imageHeight;

        NormalizedParams(double fx, double fy, double cx, double cy,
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

        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("fx", fx);
            m.put("fy", fy);
            m.put("cx", cx);
            m.put("cy", cy);
            m.put("k1", k1);
            m.put("k2", k2);
            m.put("k3", k3);
            m.put("p1", p1);
            m.put("p2", p2);
            if (imageWidth != null) {
                m.put("image_width", imageWidth);
            }
            if (imageHeight != null) {
                m.put("image_height", imageHeight);
            }
            m.put("radial_distortion_model", "brown_conrady");
            m.put("tangential_correction", true);
            return m;
        }
    }
}
