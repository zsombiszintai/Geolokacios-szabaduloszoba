package com.cityscape.geoszabaduloszobabackend.repository;

import com.cityscape.geoszabaduloszobabackend.model.entity.ModerationPromptVersionEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.ModerationPromptVersionEntity.Status;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ModerationPromptVersionRepository extends JpaRepository<ModerationPromptVersionEntity, Long> {
    Optional<ModerationPromptVersionEntity> findFirstByStatusOrderByIdDesc(Status status);
    Optional<ModerationPromptVersionEntity> findFirstByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(
            Status status, Instant now);
    boolean existsBySourceDecisionId(Long sourceDecisionId);
    List<ModerationPromptVersionEntity> findTop5ByStatusInOrderByReviewedAtDescIdDesc(Collection<Status> statuses);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ModerationPromptVersionEntity> findForUpdateById(Long id);
}
