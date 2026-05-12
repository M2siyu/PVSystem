package com.pvsystem.controller;

import com.pvsystem.config.PvVideoProperties;
import com.pvsystem.service.VideoStreamService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * SRS 表 4.1.2.1：{@code http://[服务器IP]/[stream_id]/hls.m3u8} 形式的 HLS 主列表别名，
 * 内部重写分片路径指向 {@code /media/hls/{streamKey}/}；streamKey 为所选方案输出目录（如 fusion-plan-3）。
 */
@RestController
public class PanoramaHlsAliasController {

    private final PvVideoProperties videoProperties;
    private final VideoStreamService videoStreamService;

    public PanoramaHlsAliasController(PvVideoProperties videoProperties, VideoStreamService videoStreamService) {
        this.videoProperties = videoProperties;
        this.videoStreamService = videoStreamService;
    }

    @GetMapping(value = "/{streamId}/hls.m3u8", produces = "application/vnd.apple.mpegurl")
    public ResponseEntity<String> panoramaHlsManifest(@PathVariable String streamId) throws IOException {
        if (!videoProperties.getPanoramaStreamId().equals(streamId)) {
            return ResponseEntity.notFound().build();
        }
        if (!videoStreamService.isDistributionRunning()) {
            return ResponseEntity.notFound().build();
        }
        String streamKey = videoStreamService.getBoundHlsStreamKey();
        if (streamKey == null || streamKey.isBlank()) {
            return ResponseEntity.notFound().build();
        }
        Path m3u8 = Paths.get(videoProperties.getHlsOutputDir()).resolve(streamKey).resolve("index.m3u8").normalize();
        if (!Files.isRegularFile(m3u8)) {
            return ResponseEntity.notFound().build();
        }
        String raw = Files.readString(m3u8, StandardCharsets.UTF_8);
        String prefix = "/media/hls/" + streamKey + "/";
        String rewritten = rewriteSegmentUrls(raw, prefix);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/vnd.apple.mpegurl"))
                .header("Cache-Control", "no-store")
                .body(rewritten);
    }

    static String rewriteSegmentUrls(String m3u8Body, String absolutePrefix) {
        String prefix = absolutePrefix.endsWith("/") ? absolutePrefix : absolutePrefix + "/";
        StringBuilder sb = new StringBuilder();
        for (String line : m3u8Body.split("\\r?\\n")) {
            if (line.isBlank() || line.startsWith("#")) {
                sb.append(line).append('\n');
                continue;
            }
            String seg = line.trim();
            if (seg.contains("://") || seg.startsWith("/")) {
                sb.append(line).append('\n');
            } else {
                sb.append(prefix).append(seg).append('\n');
            }
        }
        return sb.toString();
    }
}
