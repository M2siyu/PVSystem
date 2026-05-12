package com.pvsystem.service;

import com.pvsystem.dto.FusionCoordinateApiCallLogVO;
import com.pvsystem.dto.PageResult;

/**
 * 融合点坐标 API 调用日志。
 */
public interface FusionCoordinateApiLogService {

    void record(String callerSystemId,
                String authorizationHeader,
                Long configId,
                boolean success,
                int httpStatus,
                long durationMs,
                String errorMessage);

    PageResult<FusionCoordinateApiCallLogVO> page(int page, int size);
}
