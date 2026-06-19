package com.cloudcost.service;

import com.cloudcost.model.*;
import com.cloudcost.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class CloudServiceManager {

    private final CloudServiceRepository serviceRepo;
    private final CostRecordRepository costRepo;
    private final UserRepository userRepo;

    private static final Map<CloudService.ServiceType, BigDecimal> BASE_RATES = Map.of(
        CloudService.ServiceType.EC2,         new BigDecimal("0.0960"),
        CloudService.ServiceType.S3,          new BigDecimal("0.0230"),
        CloudService.ServiceType.RDS,         new BigDecimal("0.1700"),
        CloudService.ServiceType.LAMBDA,      new BigDecimal("0.0002"),
        CloudService.ServiceType.CLOUDFRONT,  new BigDecimal("0.0085"),
        CloudService.ServiceType.EKS,         new BigDecimal("0.1000"),
        CloudService.ServiceType.ELASTICACHE, new BigDecimal("0.0680"),
        CloudService.ServiceType.SNS,         new BigDecimal("0.0005")
    );

    @Transactional
    public CloudService launchService(Long userId, String type, String name,
                                       String region, BigDecimal budget, String config) {
        User user = userRepo.findById(userId).orElseThrow(() -> new RuntimeException("User not found"));
        CloudService svc = CloudService.builder()
            .user(user)
            .serviceType(CloudService.ServiceType.valueOf(type))
            .serviceName(name)
            .region(region != null ? region : "us-east-1")
            .monthlyBudget(budget)
            .config(config)
            .status(CloudService.ServiceStatus.RUNNING)
            .build();
        return serviceRepo.save(svc);
    }

    @Transactional
    public CloudService updateStatus(Long serviceId, Long userId, CloudService.ServiceStatus status) {
        CloudService svc = serviceRepo.findById(serviceId)
            .orElseThrow(() -> new RuntimeException("Service not found"));
        if (!svc.getUser().getId().equals(userId)) throw new RuntimeException("Unauthorized");
        svc.setStatus(status);
        if (status == CloudService.ServiceStatus.TERMINATED)
            svc.setTerminatedAt(LocalDateTime.now());
        return serviceRepo.save(svc);
    }

    public List<CloudService> getUserServices(Long userId) {
        return serviceRepo.findByUserIdOrderByLaunchedAtDesc(userId);
    }

    @Transactional
    public CostRecord recordCost(CloudService svc, BigDecimal cost) {
        return costRepo.save(CostRecord.builder().service(svc).user(svc.getUser()).cost(cost).build());
    }

    public BigDecimal getRate(CloudService.ServiceType type) {
        return BASE_RATES.getOrDefault(type, new BigDecimal("0.05"));
    }

    public BigDecimal simulateCost(CloudService.ServiceType type) {
        double variation = 0.85 + Math.random() * 0.30;
        return getRate(type).multiply(BigDecimal.valueOf(variation)).setScale(4, RoundingMode.HALF_UP);
    }
}
