package com.pvsystem.dto;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;

/**
 * 单路 FFmpeg {@code remap} 所需的临时坐标图与工作目录（进程结束后应删除）。
 */
public final class DistortionRemapArtifacts {

    private final Path workDir;
    private final Path mapX;
    private final Path mapY;
    private final int width;
    private final int height;

    public DistortionRemapArtifacts(Path workDir, Path mapX, Path mapY, int width, int height) {
        this.workDir = workDir;
        this.mapX = mapX;
        this.mapY = mapY;
        this.width = width;
        this.height = height;
    }

    public Path mapX() {
        return mapX;
    }

    public Path mapY() {
        return mapY;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public void deleteSilently() {
        if (workDir == null) {
            return;
        }
        try {
            Files.walkFileTree(workDir, new SimpleFileVisitor<Path>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    Files.deleteIfExists(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                    Files.deleteIfExists(dir);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException ignored) {
        }
    }
}
