package com.pvsystem.util;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * 为 FFmpeg {@code remap} 滤波器生成 16bit 单通道原始图（每像素 uint16 为整型像素索引）。
 * 对每个输出像素 (col,row)（与无畸变针孔网格对齐），写入应从畸变源图采样的 (x_src, y_src)。
 */
public final class BrownConradyRemapGenerator {

    private BrownConradyRemapGenerator() {
    }

    public static void writeGray16LeMapFiles(Path mapX, Path mapY, int width, int height,
                                             CalibrationIntrinsicsRecord p) throws IOException {
        if (width <= 1 || height <= 1) {
            throw new IllegalArgumentException("无效的 remap 尺寸: " + width + "x" + height);
        }
        double fx = p.fx();
        double fy = p.fy();
        double cx = p.cx();
        double cy = p.cy();
        double k1 = p.k1();
        double k2 = p.k2();
        double k3 = p.k3();
        double p1 = p.p1();
        double p2 = p.p2();
        int wLim = width - 1;
        int hLim = height - 1;
        double[] xy = new double[2];
        ByteBuffer rowBufX = ByteBuffer.allocate(width * 2).order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer rowBufY = ByteBuffer.allocate(width * 2).order(ByteOrder.LITTLE_ENDIAN);
        try (FileChannel chX = FileChannel.open(mapX, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
             FileChannel chY = FileChannel.open(mapY, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            for (int row = 0; row < height; row++) {
                rowBufX.clear();
                rowBufY.clear();
                for (int col = 0; col < width; col++) {
                    double xn = (col - cx) / fx;
                    double yn = (row - cy) / fy;
                    CalibrationIntrinsicsRecord.distortNormalized(xn, yn, k1, k2, k3, p1, p2, xy);
                    double uSrc = fx * xy[0] + cx;
                    double vSrc = fy * xy[1] + cy;
                    int xs = (int) Math.round(uSrc);
                    int ys = (int) Math.round(vSrc);
                    if (xs < 0) {
                        xs = 0;
                    } else if (xs > wLim) {
                        xs = wLim;
                    }
                    if (ys < 0) {
                        ys = 0;
                    } else if (ys > hLim) {
                        ys = hLim;
                    }
                    putU16Le(rowBufX, xs);
                    putU16Le(rowBufY, ys);
                }
                rowBufX.flip();
                rowBufY.flip();
                chX.write(rowBufX);
                chY.write(rowBufY);
            }
        }
    }

    private static void putU16Le(ByteBuffer buf, int unsigned) {
        int v = unsigned & 0xffff;
        buf.put((byte) (v & 0xff));
        buf.put((byte) ((v >> 8) & 0xff));
    }
}
