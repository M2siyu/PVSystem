package com.pvsystem.service;

import com.pvsystem.entity.CameraCalibration;

/**
 * 从磁盘读取已绑定标定文件并重新校验；磁盘失效时尝试回退库内 normalized 快照。
 */
public interface CameraCalibrationDiskRevalidationService {

    /**
     * 若存在 storedRelativePath，则从 calibration 根目录加载文件并校验，必要时更新库内记录。
     *
     * @return 更新后的实体（可能与入参为同一实例）
     */
    CameraCalibration revalidateFromDisk(CameraCalibration row);
}
