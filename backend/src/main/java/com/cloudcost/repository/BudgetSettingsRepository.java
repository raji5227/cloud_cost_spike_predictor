package com.cloudcost.repository;

import com.cloudcost.model.BudgetSettings;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.Optional;

@Repository
public interface BudgetSettingsRepository extends JpaRepository<BudgetSettings, Long> {
    Optional<BudgetSettings> findByUserId(Long userId);
}
