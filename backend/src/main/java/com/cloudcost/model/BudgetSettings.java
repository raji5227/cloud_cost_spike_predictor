package com.cloudcost.model;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "budget_settings")
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class BudgetSettings {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(name = "monthly_limit", precision = 10, scale = 2)
    private BigDecimal monthlyLimit;

    @Column(name = "spike_threshold_percent", precision = 5, scale = 2)
    private BigDecimal spikeThresholdPercent;

    @Column(name = "alert_email_enabled")
    private Boolean alertEmailEnabled;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist @PreUpdate
    protected void onSave() {
        updatedAt = LocalDateTime.now();
        if (monthlyLimit == null) monthlyLimit = new BigDecimal("1000.00");
        if (spikeThresholdPercent == null) spikeThresholdPercent = new BigDecimal("30.00");
        if (alertEmailEnabled == null) alertEmailEnabled = true;
    }
}
