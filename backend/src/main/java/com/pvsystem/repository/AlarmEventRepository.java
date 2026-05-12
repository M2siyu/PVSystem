package com.pvsystem.repository;

import com.pvsystem.entity.AlarmEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AlarmEventRepository extends JpaRepository<AlarmEvent, Long>, JpaSpecificationExecutor<AlarmEvent> {

    List<AlarmEvent> findByStatusInOrderByAlarmTimeDesc(List<String> statuses);

    boolean existsByRemark(String remark);
}
