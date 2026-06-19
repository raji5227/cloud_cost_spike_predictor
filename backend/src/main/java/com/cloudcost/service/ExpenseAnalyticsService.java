package com.cloudcost.service;

import com.cloudcost.model.CostRecord;
import com.cloudcost.repository.CostRecordRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ExpenseAnalyticsService {

    private final CostRecordRepository costRepo;

    @Value("${app.detection.demo-mode:true}")
    private boolean demoMode;

    public DailyExpenseView evaluateDailyExpense(Long userId) {
        LocalDate today = LocalDate.now();
        LocalDateTime todayStart = today.atStartOfDay();

        BigDecimal todayCost = costRepo.sumCostByUserIdSince(userId, todayStart);
        if (todayCost == null) todayCost = BigDecimal.ZERO;

        if (demoMode) {
            return evaluateDemoDaily(userId, todayStart, todayCost);
        }
        return evaluateHistoricalDaily(userId, today, todayStart, todayCost);
    }

    private DailyExpenseView evaluateDemoDaily(Long userId, LocalDateTime todayStart, BigDecimal todayCost) {
        List<CostRecord> todayRecords = costRepo.findByUserIdAndRecordedAtAfterOrderByRecordedAtAsc(userId, todayStart);
        int n = todayRecords.size();

        if (n < 3) {
            return new DailyExpenseView(todayCost, BigDecimal.ZERO, false);
        }

        int baselineCount = Math.max(2, n / 2);
        BigDecimal baselineSum = todayRecords.subList(0, baselineCount).stream()
            .map(CostRecord::getCost)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal baselineAvg = baselineSum.divide(BigDecimal.valueOf(baselineCount), 4, RoundingMode.HALF_UP);
        BigDecimal expectedTotal = baselineAvg.multiply(BigDecimal.valueOf(n));

        boolean exceeded = expectedTotal.compareTo(BigDecimal.ZERO) > 0
            && todayCost.compareTo(expectedTotal.multiply(new BigDecimal("1.12"))) > 0;

        return new DailyExpenseView(
            todayCost.setScale(4, RoundingMode.HALF_UP),
            baselineAvg.setScale(4, RoundingMode.HALF_UP),
            exceeded
        );
    }

    private DailyExpenseView evaluateHistoricalDaily(Long userId, LocalDate today,
                                                      LocalDateTime todayStart, BigDecimal todayCost) {
        LocalDateTime historyStart = todayStart.minusDays(7);
        List<Object[]> dailyRows = costRepo.sumCostByUserIdGroupedByDay(userId, historyStart);

        BigDecimal priorTotal = BigDecimal.ZERO;
        int priorDays = 0;
        for (Object[] row : dailyRows) {
            LocalDate day = toLocalDate(row[0]);
            if (!day.isBefore(today)) continue;
            priorTotal = priorTotal.add(toBigDecimal(row[1]));
            priorDays++;
        }

        BigDecimal avgDaily = priorDays > 0
            ? priorTotal.divide(BigDecimal.valueOf(priorDays), 4, RoundingMode.HALF_UP)
            : BigDecimal.ZERO;
        boolean exceeded = priorDays > 0 && avgDaily.compareTo(BigDecimal.ZERO) > 0
            && todayCost.compareTo(avgDaily) > 0;

        return new DailyExpenseView(
            todayCost.setScale(4, RoundingMode.HALF_UP),
            avgDaily.setScale(4, RoundingMode.HALF_UP),
            exceeded
        );
    }

    private LocalDate toLocalDate(Object value) {
        if (value instanceof java.sql.Date d) return d.toLocalDate();
        if (value instanceof LocalDate d) return d;
        return LocalDate.parse(value.toString());
    }

    private BigDecimal toBigDecimal(Object value) {
        if (value instanceof BigDecimal b) return b;
        if (value instanceof Number n) return BigDecimal.valueOf(n.doubleValue());
        return new BigDecimal(value.toString());
    }

    public record DailyExpenseView(BigDecimal todayCost, BigDecimal dailyAvgCost, boolean exceeded) {}
}
