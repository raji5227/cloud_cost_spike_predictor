package com.cloudcost.service;

import com.cloudcost.model.*;
import com.cloudcost.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
@Slf4j
public class AnomalyDetectionService {

    private final CloudServiceRepository serviceRepo;
    private final CostRecordRepository costRepo;
    private final AlertRepository alertRepo;
    private final BudgetSettingsRepository budgetRepo;
    private final UserRepository userRepo;
    private final EmailService emailService;
    private final CloudServiceManager serviceManager;
    private final ExpenseAnalyticsService expenseAnalytics;

    private final Map<Long, Integer> serviceCycles = new ConcurrentHashMap<>();

    @Value("${app.detection.demo-mode:true}")
    private boolean demoMode;

    @Value("${app.detection.spike-chance:0.45}")
    private double spikeChance;

    @Value("${app.detection.spike-cooldown-minutes:2}")
    private int spikeCooldownMinutes;

    @Value("${app.detection.min-baseline-records:2}")
    private int minBaselineRecords;

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        log.info("Detection ready — demo={}, alerts typically within 45–60s after adding a service", demoMode);
    }

    public void triggerNow() {
        runDetection();
    }

    @Scheduled(
        initialDelayString = "${app.detection.initial-delay-ms:5000}",
        fixedDelayString = "${app.detection.interval-ms:15000}"
    )
    @Transactional
    public void runDetection() {
        log.debug("Running detection cycle...");
        List<CloudService> active = serviceRepo.findAll().stream()
            .filter(s -> s.getStatus() == CloudService.ServiceStatus.RUNNING).toList();

        for (CloudService svc : active) {
            try {
                int cycle = serviceCycles.merge(svc.getId(), 1, Integer::sum);
                BigDecimal cost = generateCost(svc, cycle);
                serviceManager.recordCost(svc, cost);
                checkSpike(svc, cost);
            } catch (Exception e) {
                log.error("Detection error on service {}: {}", svc.getId(), e.getMessage());
            }
        }
        checkBudgets();
        checkDailyExpenses();
    }

    private BigDecimal generateCost(CloudService svc, int cycle) {
        BigDecimal rate = serviceManager.getRate(svc.getServiceType());

        if (demoMode && cycle >= 3 && cycle <= 4) {
            double factor = 2.2 + Math.random() * 1.3;
            return rate.multiply(BigDecimal.valueOf(factor)).setScale(4, RoundingMode.HALF_UP);
        }

        if (Math.random() < spikeChance) {
            double factor = 1.6 + Math.random() * 1.4;
            return rate.multiply(BigDecimal.valueOf(factor)).setScale(4, RoundingMode.HALF_UP);
        }
        return serviceManager.simulateCost(svc.getServiceType());
    }

    private void checkSpike(CloudService svc, BigDecimal current) {
        List<CostRecord> recent = costRepo.findLastNByServiceId(svc.getId(), 6);
        if (recent.size() < minBaselineRecords + 1) return;

        BigDecimal avg = recent.stream().skip(1).map(CostRecord::getCost)
            .reduce(BigDecimal.ZERO, BigDecimal::add)
            .divide(BigDecimal.valueOf(recent.size() - 1), 4, RoundingMode.HALF_UP);

        if (avg.compareTo(BigDecimal.ZERO) == 0) return;

        double threshold = budgetRepo.findByUserId(svc.getUser().getId())
            .map(b -> b.getSpikeThresholdPercent().doubleValue()).orElse(30.0);
        if (demoMode) threshold = Math.min(threshold, 20.0);

        double deviationPct = current.subtract(avg)
            .divide(avg, 4, RoundingMode.HALF_UP)
            .multiply(BigDecimal.valueOf(100)).doubleValue();

        if (deviationPct > threshold) {
            LocalDateTime cooldown = LocalDateTime.now().minusMinutes(spikeCooldownMinutes);
            boolean recentSpike = alertRepo.findByUserIdOrderByCreatedAtDesc(svc.getUser().getId()).stream()
                .anyMatch(a -> a.getAlertType() == Alert.AlertType.SPIKE
                    && a.getService() != null && a.getService().getId().equals(svc.getId())
                    && a.getCreatedAt().isAfter(cooldown));
            if (recentSpike) return;

            String severity = deviationPct > 100 ? "CRITICAL" : deviationPct > 75 ? "HIGH" : deviationPct > 50 ? "MEDIUM" : "LOW";
            String title = "Cost spike on " + svc.getServiceName();
            String message = String.format(
                "%s (%s) reported $%.4f, which is %.1f%% above the recent average of $%.4f. Region: %s.",
                svc.getServiceName(), svc.getServiceType(), current, deviationPct, avg, svc.getRegion());

            saveAlert(svc.getUser(), svc, Alert.AlertType.SPIKE, severity, title, message, current, avg);
        }
    }

    private void checkBudgets() {
        userRepo.findAll().forEach(user -> {
            budgetRepo.findByUserId(user.getId()).ifPresent(settings -> {
                LocalDateTime monthStart = LocalDateTime.now().withDayOfMonth(1).withHour(0).withMinute(0).withSecond(0);
                BigDecimal total = costRepo.sumCostByUserIdSince(user.getId(), monthStart);
                if (total == null) return;

                BigDecimal estimated;
                if (demoMode) {
                    LocalDateTime todayStart = LocalDateTime.now().toLocalDate().atStartOfDay();
                    BigDecimal today = costRepo.sumCostByUserIdSince(user.getId(), todayStart);
                    if (today == null || today.compareTo(BigDecimal.ZERO) <= 0) return;
                    estimated = today.multiply(new BigDecimal("30"));
                } else {
                    estimated = total.divide(BigDecimal.valueOf(30), 4, RoundingMode.HALF_UP);
                }

                BigDecimal triggerAt = demoMode
                    ? settings.getMonthlyLimit().multiply(new BigDecimal("0.05"))
                    : settings.getMonthlyLimit();

                if (estimated.compareTo(triggerAt) > 0) {
                    LocalDateTime cooldownStart = demoMode
                        ? LocalDateTime.now().minusMinutes(5)
                        : monthStart;
                    boolean alreadySent = alertRepo.findByUserIdOrderByCreatedAtDesc(user.getId()).stream()
                        .anyMatch(a -> a.getAlertType() == Alert.AlertType.BUDGET_EXCEEDED
                            && a.getCreatedAt().isAfter(cooldownStart));
                    if (!alreadySent) {
                        String msg = String.format(
                            "Estimated monthly spend of $%.2f has exceeded your budget limit of $%.2f.",
                            estimated, settings.getMonthlyLimit());
                        saveAlert(user, null, Alert.AlertType.BUDGET_EXCEEDED, "CRITICAL",
                            "Monthly budget exceeded", msg, estimated, settings.getMonthlyLimit());
                    }
                }
            });
        });
    }

    private void checkDailyExpenses() {
        LocalDateTime todayStart = LocalDateTime.now().toLocalDate().atStartOfDay();
        LocalDateTime cooldownStart = demoMode
            ? LocalDateTime.now().minusMinutes(3)
            : todayStart;

        userRepo.findAll().forEach(user -> {
            ExpenseAnalyticsService.DailyExpenseView view = expenseAnalytics.evaluateDailyExpense(user.getId());
            if (!view.exceeded() || view.todayCost().compareTo(BigDecimal.ZERO) <= 0) return;

            boolean alreadySent = alertRepo.findByUserIdOrderByCreatedAtDesc(user.getId()).stream()
                .anyMatch(a -> a.getAlertType() == Alert.AlertType.ANOMALY
                    && a.getCreatedAt().isAfter(cooldownStart));
            if (alreadySent) return;

            BigDecimal todayCost = view.todayCost();
            BigDecimal avgDaily = view.dailyAvgCost();
            double exceedPct = avgDaily.compareTo(BigDecimal.ZERO) > 0
                ? todayCost.subtract(avgDaily).divide(avgDaily, 4, RoundingMode.HALF_UP)
                    .multiply(BigDecimal.valueOf(100)).doubleValue()
                : 0;

            String severity = exceedPct > 100 ? "CRITICAL" : exceedPct > 50 ? "HIGH" : exceedPct > 25 ? "MEDIUM" : "LOW";
            String title = "Daily spend above average";
            String avgLabel = demoMode ? "recent per-reading average" : "7-day daily average";
            String message = String.format(
                "Today's total is $%.4f, above your %s of $%.4f (%.1f%% higher). Review your active services.",
                todayCost, avgLabel, avgDaily, exceedPct);

            saveAlert(user, null, Alert.AlertType.ANOMALY, severity, title, message, todayCost, avgDaily);
        });
    }

    private void saveAlert(User user, CloudService svc, Alert.AlertType type, String severity,
                            String title, String message, BigDecimal cost, BigDecimal threshold) {
        Alert alert = Alert.builder()
            .user(user).service(svc)
            .alertType(type).severity(Alert.Severity.valueOf(severity))
            .title(title).message(message)
            .costValue(cost).thresholdValue(threshold)
            .build();
        alert = alertRepo.save(alert);

        boolean emailEnabled = budgetRepo.findByUserId(user.getId())
            .map(b -> Boolean.TRUE.equals(b.getAlertEmailEnabled())).orElse(true);
        if (emailEnabled) {
            emailService.sendAlertEmail(user.getEmail(), user.getName(), title, message, severity, cost);
            alert.setEmailSent(true);
            alertRepo.save(alert);
        }
        log.info("Alert created for {} — {}", user.getEmail(), title);
    }
}
