package com.cloudcost.model;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "cloud_services")
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class CloudService {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "service_type", nullable = false)
    private ServiceType serviceType;

    @Column(name = "service_name", nullable = false)
    private String serviceName;

    @Column(name = "region")
    private String region;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private ServiceStatus status;

    @Column(name = "config", columnDefinition = "JSON")
    private String config;

    @Column(name = "monthly_budget", precision = 10, scale = 2)
    private BigDecimal monthlyBudget;

    @Column(name = "launched_at", updatable = false)
    private LocalDateTime launchedAt;

    @Column(name = "terminated_at")
    private LocalDateTime terminatedAt;

    @PrePersist
    protected void onCreate() {
        launchedAt = LocalDateTime.now();
        if (status == null) status = ServiceStatus.RUNNING;
        if (region == null) region = "us-east-1";
    }

    public enum ServiceType { EC2, S3, RDS, LAMBDA, CLOUDFRONT, EKS, ELASTICACHE, SNS }
    public enum ServiceStatus { RUNNING, STOPPED, PENDING, TERMINATED }
}
