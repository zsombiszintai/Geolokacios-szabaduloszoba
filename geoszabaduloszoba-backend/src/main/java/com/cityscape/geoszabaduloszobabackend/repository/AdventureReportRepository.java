package com.cityscape.geoszabaduloszobabackend.repository;

import com.cityscape.geoszabaduloszobabackend.model.entity.AdventureReportEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AdventureReportRepository extends JpaRepository<AdventureReportEntity, Long> {
    List<PendingReport> findTop3ByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(
            AdventureReportEntity.Status status, Instant now);

    Optional<AdventureReportEntity> findByAdventureIdAndReporterIdAndCategoryAndOpenSlot(
            Long adventureId, Long reporterId, AdventureReportEntity.Category category, Integer openSlot);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<AdventureReportEntity> findForUpdateById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<AdventureReportEntity> findForUpdateByIdAndAdventureId(Long id, Long adventureId);

    interface PendingReport {
        Long getId();
        AdventureReference getAdventure();
    }

    interface AdventureReference {
        Long getId();
    }

}
