package com.cityscape.geoszabaduloszobabackend.scheduler;

import com.cityscape.geoszabaduloszobabackend.model.entity.AdventureReportEntity;
import com.cityscape.geoszabaduloszobabackend.repository.AdventureReportRepository;
import com.cityscape.geoszabaduloszobabackend.service.AdventureReportService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class AdventureReportScheduler {
    private final AdventureReportRepository reports;
    private final AdventureReportService service;

    @Scheduled(initialDelayString = "${cityscape.reports.initial-delay-ms:5000}",
            fixedDelayString = "${cityscape.reports.fixed-delay-ms:50000}")
    public void reviewPendingReports() {
        List<AdventureReportRepository.PendingReport> pending =
                reports.findTop3ByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(AdventureReportEntity.Status.PENDING, Instant.now());
        if (!pending.isEmpty()) {
            log.info("Ütemezett jelentésvizsgálat indul: jelentésekSzáma={}", pending.size());
        }
        for (AdventureReportRepository.PendingReport report : pending) {
            try {
                service.review(report.getAdventure().getId(), report.getId());
            } catch (RuntimeException error) {
                log.warn("Ütemezett jelentésvizsgálat sikertelen: jelentésId={}, hibatípus={}",
                        report.getId(), error.getClass().getSimpleName());
                service.defer(report.getId());
            }
        }
    }
}
