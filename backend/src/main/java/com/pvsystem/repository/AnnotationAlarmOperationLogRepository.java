package com.pvsystem.repository;

import com.pvsystem.entity.AnnotationAlarmOperationLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

@Repository
public interface AnnotationAlarmOperationLogRepository
        extends JpaRepository<AnnotationAlarmOperationLog, Long>, JpaSpecificationExecutor<AnnotationAlarmOperationLog> {
}
