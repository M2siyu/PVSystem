package com.pvsystem.repository;

import com.pvsystem.entity.VideoDevice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface VideoDeviceRepository extends JpaRepository<VideoDevice, Long> {

    boolean existsByRemark(String remark);
}
