package com.pvsystem.repository;

import com.pvsystem.entity.FusionCoordinateApiCallLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FusionCoordinateApiCallLogRepository extends JpaRepository<FusionCoordinateApiCallLog, Long> {

    Page<FusionCoordinateApiCallLog> findAllByOrderByCallTimeDesc(Pageable pageable);
}
