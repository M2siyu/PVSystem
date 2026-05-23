package com.pvsystem.repository;

import com.pvsystem.entity.CameraCalibration;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface CameraCalibrationRepository extends JpaRepository<CameraCalibration, Long> {

    Optional<CameraCalibration> findByDeviceId(Long deviceId);

    List<CameraCalibration> findByDeviceIdIn(Collection<Long> deviceIds);
}
