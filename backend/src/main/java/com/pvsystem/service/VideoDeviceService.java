package com.pvsystem.service;

import com.pvsystem.dto.BatchImportResult;
import com.pvsystem.dto.PreviewSessionDTO;
import com.pvsystem.dto.VideoDeviceDTO;
import com.pvsystem.dto.VideoDeviceSaveResult;
import com.pvsystem.entity.VideoDevice;

import java.util.List;

/**
 * 视频设备服务接口
 * 对应 RX-FR1.1 视频采集与管理
 */
public interface VideoDeviceService {

    List<VideoDevice> getDeviceList(VideoDeviceDTO query);

    VideoDevice getDeviceById(Long id);

    VideoDeviceSaveResult addDevice(VideoDevice device);

    VideoDeviceSaveResult updateDevice(VideoDevice device);

    boolean deleteDevice(Long id);

    BatchImportResult batchImportDevices(List<VideoDevice> devices);

    /** 解析 CSV 模板并逐条入库、探测；单行失败不影响其他行。 */
    BatchImportResult batchImportFromCsv(byte[] fileBytes);

    Object getDeviceStatusSummary();

    boolean deviceHeartbeat(Long id);

    PreviewSessionDTO startPreview(Long id, boolean disableDistortionRemap);

    default PreviewSessionDTO startPreview(Long id) {
        return startPreview(id, false);
    }

    void stopPreview(Long id);

    PreviewSessionDTO getPreviewStatus(Long id);
}
