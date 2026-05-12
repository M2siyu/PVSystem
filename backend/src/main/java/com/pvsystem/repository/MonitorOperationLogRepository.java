package com.pvsystem.repository;

import com.pvsystem.entity.MonitorOperationLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MonitorOperationLogRepository extends JpaRepository<MonitorOperationLog, Long> {

    List<MonitorOperationLog> findTop200ByOrderByCreateTimeDesc();
}
