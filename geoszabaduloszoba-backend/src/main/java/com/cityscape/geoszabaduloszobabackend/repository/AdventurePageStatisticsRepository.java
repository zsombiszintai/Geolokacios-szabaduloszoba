package com.cityscape.geoszabaduloszobabackend.repository;

import com.cityscape.geoszabaduloszobabackend.model.view.AdventurePageStatistics;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AdventurePageStatisticsRepository extends Repository<AdventurePageStatistics, Long> {
    Optional<AdventurePageStatistics> findByIdAndStatus(Long adventureId, String status);

    @Query("select statistics.likeCount from AdventurePageStatistics statistics where statistics.id = :adventureId")
    Optional<Long> findLikeCount(@Param("adventureId") Long adventureId);
}
