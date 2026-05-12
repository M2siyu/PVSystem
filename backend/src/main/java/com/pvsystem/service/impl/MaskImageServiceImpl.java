package com.pvsystem.service.impl;

import com.pvsystem.entity.FusionPlan;
import com.pvsystem.service.MaskImageService;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class MaskImageServiceImpl implements MaskImageService {

    private static final Pattern SIZE_PATTERN = Pattern.compile("(\\d+)\\s*[xX×]\\s*(\\d+)");

    @Override
    public byte[] generateGrayscaleMaskPng(FusionPlan plan) {
        int w = 960;
        int h = 540;
        String sizeStr = plan != null ? plan.getMaskImageSize() : null;
        if (sizeStr != null && !sizeStr.isBlank()) {
            Matcher m = SIZE_PATTERN.matcher(sizeStr.trim());
            if (m.find()) {
                w = Math.min(3840, Math.max(64, Integer.parseInt(m.group(1))));
                h = Math.min(2160, Math.max(64, Integer.parseInt(m.group(2))));
            }
        }

        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = img.createGraphics();
        try {
            g.setPaint(new GradientPaint(0, 0, Color.BLACK, w, h, Color.WHITE));
            g.fillRect(0, 0, w, h);
            g.setColor(Color.GRAY);
            g.drawRect(0, 0, w - 1, h - 1);
        } finally {
            g.dispose();
        }

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try {
            ImageIO.write(img, "png", bos);
        } catch (IOException e) {
            throw new IllegalStateException("生成 Mask PNG 失败", e);
        }
        return bos.toByteArray();
    }
}
