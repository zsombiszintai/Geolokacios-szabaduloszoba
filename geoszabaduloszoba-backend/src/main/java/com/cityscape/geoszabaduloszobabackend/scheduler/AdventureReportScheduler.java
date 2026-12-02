package com.cityscape.geoszabaduloszobabackend.scheduler;

import com.cityscape.geoszabaduloszobabackend.model.entity.AdventureReportEntity;
import com.cityscape.geoszabaduloszobabackend.repository.AdventureReportRepository;
import com.cityscape.geoszabaduloszobabackend.service.AdventureReportService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Slf4j
@Component
@RequiredArgsConstructor
public class AdventureReportScheduler {
    private final AdventureReportRepository reports;
    private final AdventureReportService service;

    @Scheduled(initialDelayString = "${cityscape.reports.initial-delay-ms:5000}",
            fixedDelayString = "${cityscape.reports.fixed-delay-ms:50000}")
    public void reviewPendingReports() {
        for (AdventureReportRepository.PendingReport report : reports.findTop3ByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(
                AdventureReportEntity.Status.PENDING, Instant.now())) {
            try {
                service.review(report.getAdventure().getId(), report.getId());
            } catch (RuntimeException error) {
                log.warn("Adventure report {} review failed and will be retried", report.getId());
                service.defer(report.getId());
            }
        }
    }
}
