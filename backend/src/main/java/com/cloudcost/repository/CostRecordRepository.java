package com.cloudcost.repository;

import com.cloudcost.model.CostRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface CostRecordRepository extends JpaRepository<CostRecord, Long> {

    List<CostRecord> findByUserIdAndRecordedAtAfterOrderByRecordedAtAsc(Long userId, LocalDateTime since);

    @Query("SELECT SUM(c.cost) FROM CostRecord c WHERE c.user.id = :userId AND c.recordedAt >= :since")
    BigDecimal sumCostByUserIdSince(@Param("userId") Long userId, @Param("since") LocalDateTime since);

    @Query("SELECT SUM(c.cost) FROM CostRecord c WHERE c.service.id = :serviceId AND c.recordedAt >= :since")
    BigDecimal sumCostByServiceIdSince(@Param("serviceId") Long serviceId, @Param("since") LocalDateTime since);

    @Query(value = "SELECT * FROM cost_records WHERE service_id = :serviceId ORDER BY recorded_at DESC LIMIT :n", nativeQuery = true)
    List<CostRecord> findLastNByServiceId(@Param("serviceId") Long serviceId, @Param("n") int n);

    @Query(value = "SELECT * FROM cost_records WHERE user_id = :userId ORDER BY recorded_at DESC LIMIT 100", nativeQuery = true)
    List<CostRecord> findRecentByUserId(@Param("userId") Long userId);

    @Query(value = "SELECT DATE(recorded_at) AS day, COALESCE(SUM(cost), 0) AS total " +
            "FROM cost_records WHERE user_id = :userId AND recorded_at >= :since " +
            "GROUP BY DATE(recorded_at) ORDER BY day", nativeQuery = true)
    List<Object[]> sumCostByUserIdGroupedByDay(@Param("userId") Long userId, @Param("since") LocalDateTime since);
}
