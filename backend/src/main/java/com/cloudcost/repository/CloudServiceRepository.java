package com.cloudcost.repository;

import com.cloudcost.model.CloudService;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface CloudServiceRepository extends JpaRepository<CloudService, Long> {
    List<CloudService> findByUserIdOrderByLaunchedAtDesc(Long userId);
    List<CloudService> findByUserIdAndStatus(Long userId, CloudService.ServiceStatus status);

    @Query("SELECT COUNT(s) FROM CloudService s WHERE s.user.id = :userId AND s.status != 'TERMINATED'")
    long countActiveByUserId(Long userId);
}
