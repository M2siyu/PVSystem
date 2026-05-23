package com.pvsystem.service;

import com.pvsystem.dto.DemoCalibrationStatusDTO;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

/**
 * RX-FR1.2 畸变校正：标定上传与校验、状态查询；几何校正是否生效由有效标定决定。
 */
public interface DemoProcessingService {

    void saveCalibrationFile(long deviceId, MultipartFile file) throws IOException;

    DemoCalibrationStatusDTO getCalibrationStatus(long deviceId);

    /** 已持久化绑定标定文件的设备 ID 列表（不含磁盘重校验） */
    List<Long> listBoundCalibrationDeviceIds();

    /** 解除设备与标定参数文件的绑定，并清理磁盘文件 */
    void unbindCalibration(long deviceId);
}
