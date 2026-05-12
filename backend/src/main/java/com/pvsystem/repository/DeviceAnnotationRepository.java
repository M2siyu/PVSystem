package com.pvsystem.repository;

import com.pvsystem.entity.DeviceAnnotation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface DeviceAnnotationRepository extends JpaRepository<DeviceAnnotation, Long> {
}
