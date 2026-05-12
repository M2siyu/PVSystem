package com.pvsystem.repository;

import com.pvsystem.entity.FusionSwitchHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface FusionSwitchHistoryRepository extends JpaRepository<FusionSwitchHistory, Long> {

    List<FusionSwitchHistory> findAllByOrderBySwitchTimeDesc();
}
