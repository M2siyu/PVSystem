package com.pvsystem.controller;

import com.pvsystem.dto.ApiResponse;
import com.pvsystem.dto.BatchImportResult;
import com.pvsystem.dto.PreviewSessionDTO;
import com.pvsystem.dto.VideoDeviceDTO;
import com.pvsystem.dto.VideoDeviceSaveResult;
import com.pvsystem.entity.VideoDevice;
import com.pvsystem.service.VideoDeviceService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 视频设备管理控制器
 * 对应RX-FR1.1 视频采集与管理
 * 接口: RX-IFA2 视频流输入接口
 */
@RestController
@RequestMapping("/api/v1/video/device")
public class VideoDeviceController {

    @Autowired
    private VideoDeviceService videoDeviceService;

    @GetMapping("/list")
    public ApiResponse<List<VideoDevice>> getDeviceList(VideoDeviceDTO query) {
        List<VideoDevice> list = videoDeviceService.getDeviceList(query);
        return ApiResponse.success(list);
    }

    @GetMapping("/{id}")
    public ApiResponse<VideoDevice> getDeviceById(@PathVariable Long id) {
        VideoDevice device = videoDeviceService.getDeviceById(id);
        if (device != null) {
            return ApiResponse.success(device);
        }
        return ApiResponse.error(404, "设备不存在");
    }

    @PostMapping
    public ApiResponse<VideoDeviceSaveResult> addDevice(@RequestBody VideoDevice device) {
        VideoDeviceSaveResult result = videoDeviceService.addDevice(device);
        return ApiResponse.success(result);
    }

    @PutMapping
    public ApiResponse<VideoDeviceSaveResult> updateDevice(@RequestBody VideoDevice device) {
        VideoDeviceSaveResult result = videoDeviceService.updateDevice(device);
        if (!result.isPersisted()) {
            return ApiResponse.error(404, "设备不存在");
        }
        return ApiResponse.success(result);
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Boolean> deleteDevice(@PathVariable Long id) {
        boolean result = videoDeviceService.deleteDevice(id);
        return result ? ApiResponse.<Boolean>success(true) : ApiResponse.error("删除失败");
    }

    @PostMapping("/batch")
    public ApiResponse<BatchImportResult> batchImport(@RequestBody List<VideoDevice> devices) {
        return ApiResponse.success(videoDeviceService.batchImportDevices(devices));
    }

    /**
     * 下载 CSV 批量导入模板（UTF-8，含示例行）。
     */
    @GetMapping("/import/template")
    public ResponseEntity<byte[]> downloadImportTemplate() {
        String csv = "deviceName,deviceIp,devicePort,protocolType,deviceType,username,password,rtspPath\n"
                + "示例枪机-01,192.168.1.100,554,RTSP,枪机,admin,123456,/Streaming/Channels/101\n";
        byte[] body = csv.getBytes(StandardCharsets.UTF_8);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType("text/csv; charset=UTF-8"));
        headers.set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"video-device-import-template.csv\"");
        return ResponseEntity.ok().headers(headers).body(body);
    }

    /**
     * 上传 CSV 批量导入（与模板列一致）。
     */
    @PostMapping(value = "/batch/csv", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<BatchImportResult> batchImportCsv(@RequestPart("file") MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            return ApiResponse.error(400, "请上传 CSV 文件");
        }
        String name = file.getOriginalFilename() != null ? file.getOriginalFilename() : "";
        if (!name.toLowerCase().endsWith(".csv")) {
            return ApiResponse.error(400, "请上传 .csv 格式文件（Excel 可另存为 CSV）");
        }
        return ApiResponse.success(videoDeviceService.batchImportFromCsv(file.getBytes()));
    }

    @GetMapping("/status/summary")
    public ApiResponse<Object> getDeviceStatusSummary() {
        Object summary = videoDeviceService.getDeviceStatusSummary();
        return ApiResponse.success(summary);
    }

    @PostMapping("/{id}/heartbeat")
    public ApiResponse<Boolean> deviceHeartbeat(@PathVariable Long id) {
        boolean result = videoDeviceService.deviceHeartbeat(id);
        return result ? ApiResponse.<Boolean>success(true) : ApiResponse.error("心跳检测失败");
    }

    @PostMapping("/{id}/preview/start")
    public ApiResponse<PreviewSessionDTO> startPreview(
            @PathVariable Long id,
            @RequestParam(value = "disableDistortionRemap", defaultValue = "false") boolean disableDistortionRemap) {
        try {
            return ApiResponse.success(videoDeviceService.startPreview(id, disableDistortionRemap));
        } catch (IllegalArgumentException e) {
            return ApiResponse.error(404, e.getMessage());
        } catch (IllegalStateException e) {
            return ApiResponse.error(400, e.getMessage());
        }
    }

    @PostMapping("/{id}/preview/stop")
    public ApiResponse<String> stopPreview(@PathVariable Long id) {
        videoDeviceService.stopPreview(id);
        return ApiResponse.success("已停止预览");
    }

    @GetMapping("/{id}/preview/status")
    public ApiResponse<PreviewSessionDTO> previewStatus(@PathVariable Long id) {
        return ApiResponse.success(videoDeviceService.getPreviewStatus(id));
    }
}
