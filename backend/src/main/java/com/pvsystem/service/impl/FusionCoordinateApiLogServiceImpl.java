package com.pvsystem.service.impl;

import com.pvsystem.dto.FusionCoordinateApiCallLogVO;
import com.pvsystem.dto.PageResult;
import com.pvsystem.entity.FusionCoordinateApiCallLog;
import com.pvsystem.repository.FusionCoordinateApiCallLogRepository;
import com.pvsystem.service.FusionCoordinateApiLogService;
import com.pvsystem.util.TokenMaskUtil;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.stream.Collectors;

@Service
public class FusionCoordinateApiLogServiceImpl implements FusionCoordinateApiLogService {

    private final FusionCoordinateApiCallLogRepository repository;

    public FusionCoordinateApiLogServiceImpl(FusionCoordinateApiCallLogRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public void record(String callerSystemId,
                       String authorizationHeader,
                       Long configId,
                       boolean success,
                       int httpStatus,
                       long durationMs,
                       String errorMessage) {
        FusionCoordinateApiCallLog row = new FusionCoordinateApiCallLog();
        row.setCallTime(LocalDateTime.now());
        row.setCallerSystemId(callerSystemId != null && !callerSystemId.isBlank() ? callerSystemId.trim() : "UNKNOWN");
        row.setTokenMasked(TokenMaskUtil.maskAuthorizationHeader(authorizationHeader));
        row.setConfigId(configId);
        row.setSuccess(success);
        row.setHttpStatus(httpStatus);
        row.setDurationMs(durationMs);
        if (errorMessage != null && errorMessage.length() > 500) {
            row.setErrorMessage(errorMessage.substring(0, 500));
        } else {
            row.setErrorMessage(errorMessage);
        }
        repository.save(row);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<FusionCoordinateApiCallLogVO> page(int page, int size) {
        int p = Math.max(0, page);
        int s = Math.min(100, Math.max(1, size));
        Page<FusionCoordinateApiCallLog> result =
                repository.findAllByOrderByCallTimeDesc(PageRequest.of(p, s));
        PageResult<FusionCoordinateApiCallLogVO> out = new PageResult<>();
        out.setContent(result.getContent().stream().map(this::toVo).collect(Collectors.toList()));
        out.setTotalElements(result.getTotalElements());
        out.setTotalPages(result.getTotalPages());
        out.setNumber(result.getNumber());
        out.setSize(result.getSize());
        return out;
    }

    private FusionCoordinateApiCallLogVO toVo(FusionCoordinateApiCallLog e) {
        FusionCoordinateApiCallLogVO vo = new FusionCoordinateApiCallLogVO();
        vo.setId(e.getId());
        vo.setCallTime(e.getCallTime());
        vo.setCallerSystemId(e.getCallerSystemId());
        vo.setTokenMasked(e.getTokenMasked());
        vo.setConfigId(e.getConfigId());
        vo.setSuccess(e.getSuccess());
        vo.setHttpStatus(e.getHttpStatus());
        vo.setDurationMs(e.getDurationMs());
        vo.setErrorMessage(e.getErrorMessage());
        return vo;
    }
}
