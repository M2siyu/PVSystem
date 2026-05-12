package com.pvsystem.repository;

import com.pvsystem.entity.MonitorAlert;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MonitorAlertRepository extends JpaRepository<MonitorAlert, Long> {

    List<MonitorAlert> findByStatusOrderByOccurredAtDesc(String status);

    boolean existsByDeviceIdAndAlarmTypeAndStatus(Long deviceId, String alarmType, String status);
}
