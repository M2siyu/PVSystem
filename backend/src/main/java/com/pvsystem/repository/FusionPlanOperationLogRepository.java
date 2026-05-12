package com.pvsystem.repository;

import com.pvsystem.entity.FusionPlanOperationLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface FusionPlanOperationLogRepository extends JpaRepository<FusionPlanOperationLog, Long> {

    List<FusionPlanOperationLog> findTop100ByOrderByCreateTimeDesc();
}
