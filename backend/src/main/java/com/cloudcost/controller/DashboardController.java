package com.cloudcost.controller;

import com.cloudcost.dto.AuthDto;
import com.cloudcost.model.*;
import com.cloudcost.repository.*;
import com.cloudcost.service.CloudServiceManager;
import com.cloudcost.service.AnomalyDetectionService;
import com.cloudcost.service.EmailService;
import com.cloudcost.service.ExpenseAnalyticsService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class DashboardController {

    private final CloudServiceManager svcMgr;
    private final AnomalyDetectionService detectionService;
    private final ExpenseAnalyticsService expenseAnalytics;
    private final CloudServiceRepository svcRepo;
    private final CostRecordRepository costRepo;
    private final AlertRepository alertRepo;
    private final BudgetSettingsRepository budgetRepo;
    private final UserRepository userRepo;
    private final EmailService emailService;

    private Long uid(Authentication a) { return (Long) a.getDetails(); }

    private Map<String, Object> dailyExpenseStats(Long userId) {
        ExpenseAnalyticsService.DailyExpenseView view = expenseAnalytics.evaluateDailyExpense(userId);
        Map<String, Object> stats = new HashMap<>();
        stats.put("todayCost", view.todayCost());
        stats.put("dailyAvgCost", view.dailyAvgCost());
        stats.put("dailyExpenseExceeded", view.exceeded());
        return stats;
    }

    // ─── Dashboard ────────────────────────────────────────────────────
    @GetMapping("/dashboard")
    public ResponseEntity<AuthDto.ApiResponse<Map<String, Object>>> dashboard(Authentication auth) {
        Long userId = uid(auth);
        LocalDateTime monthStart = LocalDateTime.now().withDayOfMonth(1).withHour(0).withMinute(0).withSecond(0);
        LocalDateTime dayAgo = LocalDateTime.now().minusHours(24);

        BigDecimal monthCost = costRepo.sumCostByUserIdSince(userId, monthStart);
        BigDecimal dayCost = costRepo.sumCostByUserIdSince(userId, dayAgo);
        long activeSvcs = svcRepo.countActiveByUserId(userId);
        long unreadAlerts = alertRepo.countByUserIdAndIsReadFalse(userId);
        BudgetSettings budget = budgetRepo.findByUserId(userId).orElse(null);
        List<CostRecord> trend = costRepo.findByUserIdAndRecordedAtAfterOrderByRecordedAtAsc(userId, LocalDateTime.now().minusDays(7));

        Map<String, Object> data = new HashMap<>();
        data.put("monthCost", monthCost != null ? monthCost.setScale(4, Ro
            undingMode.HALF_UP) : BigDecimal.ZERO);
        data.put("dayCost",   dayCost   != null ? dayCost.setScale(4, RoundingMode.HALF_UP)   : BigDecimal.ZERO);
        data.put("activeServices", activeSvcs);
        data.put("unreadAlerts",   unreadAlerts);
        data.put("monthlyLimit", budget != null ? budget.getMonthlyLimit() : new BigDecimal("1000.00"));
        data.putAll(dailyExpenseStats(userId));
        data.put("recentCostRecords", trend.stream().map(r -> Map.of(
            "time", r.getRecordedAt().toString(),
            "cost", r.getCost(),
            "service", r.getService().getServiceName()
        )).toList());
        return ResponseEntity.ok(AuthDto.ApiResponse.ok(data));
    }

    // ─── Services ─────────────────────────────────────────────────────
    @GetMapping("/services")
    public ResponseEntity<AuthDto.ApiResponse<List<Map<String, Object>>>> services(Authentication auth) {
        Long userId = uid(auth);
        LocalDateTime monthStart = LocalDateTime.now().withDayOfMonth(1).withHour(0).withMinute(0).withSecond(0);
        List<Map<String, Object>> result = svcMgr.getUserServices(userId).stream().map(s -> {
            BigDecimal mc = costRepo.sumCostByServiceIdSince(s.getId(), monthStart);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", s.getId());
            m.put("serviceType", s.getServiceType());
            m.put("serviceName", s.getServiceName());
            m.put("region", s.getRegion());
            m.put("status", s.getStatus());
            m.put("monthlyBudget", s.getMonthlyBudget());
            m.put("monthlyCost", mc != null ? mc.setScale(4, RoundingMode.HALF_UP) : BigDecimal.ZERO);
            m.put("launchedAt", s.getLaunchedAt());
            m.put("hourlyRate", svcMgr.getRate(s.getServiceType()));
            return m;
        }).toList();
        return ResponseEntity.ok(AuthDto.ApiResponse.ok(result));
    }

    @PostMapping("/services/launch")
    public ResponseEntity<AuthDto.ApiResponse<CloudService>> launch(
            @RequestBody Map<String, Object> body, Authentication auth) {
        try {
            Long userId = uid(auth);
            BigDecimal budget = body.get("monthlyBudget") != null
                ? new BigDecimal(body.get("monthlyBudget").toString()) : new BigDecimal("100");
            CloudService svc = svcMgr.launchService(userId,
                (String) body.get("serviceType"),
                (String) body.get("serviceName"),
                (String) body.getOrDefault("region", "us-east-1"),
                budget, null);
            detectionService.triggerNow();
            return ResponseEntity.ok(AuthDto.ApiResponse.ok("Service launched", svc));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(AuthDto.ApiResponse.error(e.getMessage()));
        }
    }

    @PatchMapping("/services/{id}/status")
    public ResponseEntity<AuthDto.ApiResponse<CloudService>> updateStatus(
            @PathVariable Long id, @RequestBody Map<String, String> body, Authentication auth) {
        try {
            CloudService.ServiceStatus status = CloudService.ServiceStatus.valueOf(body.get("status"));
            CloudService svc = svcMgr.updateStatus(id, uid(auth), status);
            return ResponseEntity.ok(AuthDto.ApiResponse.ok("Updated", svc));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(AuthDto.ApiResponse.error(e.getMessage()));
        }
    }

    // ─── Alerts ───────────────────────────────────────────────────────
    @GetMapping("/alerts")
    public ResponseEntity<AuthDto.ApiResponse<List<Map<String, Object>>>> alerts(Authentication auth) {
        List<Map<String, Object>> result = alertRepo.findByUserIdOrderByCreatedAtDesc(uid(auth))
            .stream().map(a -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", a.getId());
                m.put("alertType", a.getAlertType());
                m.put("severity", a.getSeverity());
                m.put("title", a.getTitle());
                m.put("message", a.getMessage());
                m.put("costValue", a.getCostValue());
                m.put("isRead", a.getIsRead());
                m.put("createdAt", a.getCreatedAt());
                m.put("serviceName", a.getService() != null ? a.getService().getServiceName() : null);
                return m;
            }).toList();
        return ResponseEntity.ok(AuthDto.ApiResponse.ok(result));
    }

    @PostMapping("/alerts/mark-read")
    public ResponseEntity<AuthDto.ApiResponse<Void>> markAllRead(Authentication auth) {
        alertRepo.markAllReadByUserId(uid(auth));
        return ResponseEntity.ok(AuthDto.ApiResponse.ok(null));
    }

    @PatchMapping("/alerts/{id}/read")
    public ResponseEntity<AuthDto.ApiResponse<Void>> markRead(@PathVariable Long id, Authentication auth) {
        Long userId = uid(auth);
        alertRepo.findById(id).ifPresent(a -> {
            if (a.getUser().getId().equals(userId)) {
                a.setIsRead(true);
                alertRepo.save(a);
            }
        });
        return ResponseEntity.ok(AuthDto.ApiResponse.ok(null));
    }

    // ─── Profile ──────────────────────────────────────────────────────
    @GetMapping("/profile")
    public ResponseEntity<AuthDto.ApiResponse<Map<String, Object>>> profile(Authentication auth) {
        Long userId = uid(auth);
        User user = userRepo.findById(userId).orElseThrow();
        BudgetSettings b = budgetRepo.findByUserId(userId).orElse(null);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", user.getId()); data.put("name", user.getName());
        data.put("email", user.getEmail()); data.put("avatarInitials", user.getAvatarInitials());
        data.put("createdAt", user.getCreatedAt());
        if (b != null) data.put("budget", Map.of(
            "monthlyLimit", b.getMonthlyLimit(),
            "spikeThreshold", b.getSpikeThresholdPercent(),
            "emailEnabled", b.getAlertEmailEnabled()
        ));
        return ResponseEntity.ok(AuthDto.ApiResponse.ok(data));
    }

    @PutMapping("/profile/budget")
    public ResponseEntity<AuthDto.ApiResponse<BudgetSettings>> updateBudget(
            @RequestBody Map<String, Object> body, Authentication auth) {
        Long userId = uid(auth);
        User user = userRepo.findById(userId).orElseThrow();
        BudgetSettings s = budgetRepo.findByUserId(userId).orElse(BudgetSettings.builder().user(user).build());
        if (body.containsKey("monthlyLimit"))
            s.setMonthlyLimit(new BigDecimal(body.get("monthlyLimit").toString()));
        if (body.containsKey("spikeThreshold"))
            s.setSpikeThresholdPercent(new BigDecimal(body.get("spikeThreshold").toString()));
        if (body.containsKey("emailEnabled"))
            s.setAlertEmailEnabled(Boolean.parseBoolean(body.get("emailEnabled").toString()));
        return ResponseEntity.ok(AuthDto.ApiResponse.ok("Budget updated", budgetRepo.save(s)));
    }

    @PostMapping("/profile/test-email")
    public ResponseEntity<AuthDto.ApiResponse<Void>> testEmail(Authentication auth) {
        User user = userRepo.findById(uid(auth)).orElseThrow();
        boolean ok = emailService.sendTestEmail(user.getEmail(), user.getName());
        if (!ok) {
            return ResponseEntity.badRequest().body(AuthDto.ApiResponse.error(
                "Email could not be sent. Add your Gmail App Password in backend/application-local.properties and restart."));
        }
        return ResponseEntity.ok(AuthDto.ApiResponse.ok("Test email sent to " + user.getEmail(), null));
    }

    // ─── Cost History ─────────────────────────────────────────────────
    @GetMapping("/costs/history")
    public ResponseEntity<AuthDto.ApiResponse<List<Map<String, Object>>>> costHistory(Authentication auth) {
        List<Map<String, Object>> result = costRepo.findRecentByUserId(uid(auth)).stream().map(r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.getId()); m.put("cost", r.getCost());
            m.put("recordedAt", r.getRecordedAt());
            m.put("serviceName", r.getService().getServiceName());
            m.put("serviceType", r.getService().getServiceType());
            return m;
        }).toList();
        return ResponseEntity.ok(AuthDto.ApiResponse.ok(result));
    }
}
