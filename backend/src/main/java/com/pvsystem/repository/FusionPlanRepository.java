package com.pvsystem.repository;

import com.pvsystem.entity.FusionPlan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface FusionPlanRepository extends JpaRepository<FusionPlan, Long> {

    List<FusionPlan> findByIsActive(Integer isActive);

    Optional<FusionPlan> findFirstByIsActive(Integer isActive);

    boolean existsByPlanName(String planName);

    boolean existsByPlanNameAndIdNot(String planName, Long id);
}
