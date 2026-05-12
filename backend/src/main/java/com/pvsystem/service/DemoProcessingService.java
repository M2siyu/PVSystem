package com.pvsystem.service;

import com.pvsystem.dto.DemoCalibrationStatusDTO;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * RX-FR1.2 畸变校正：标定上传与校验、状态查询；几何校正是否生效由有效标定决定。
 */
public interface DemoProcessingService {

    void saveCalibrationFile(long deviceId, MultipartFile file) throws IOException;

    DemoCalibrationStatusDTO getCalibrationStatus(long deviceId);
}
