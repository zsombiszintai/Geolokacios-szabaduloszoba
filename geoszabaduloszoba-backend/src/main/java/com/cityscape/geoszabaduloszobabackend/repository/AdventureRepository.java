package com.cityscape.geoszabaduloszobabackend.repository;

import com.cityscape.geoszabaduloszobabackend.model.entity.AdventureEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.UserEntity;
import com.cityscape.geoszabaduloszobabackend.model.enums.Difficulty;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Repository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Repository
public interface AdventureRepository extends JpaRepository<AdventureEntity, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<AdventureEntity> findAdventureById(Long id);

    @Transactional(propagation = Propagation.MANDATORY)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "CALL public.delete_adventure(:adventureId)", nativeQuery = true)
    void deleteAdventure(@Param("adventureId") Long adventureId);

    List<AdventureEntity> findByTitleContainingIgnoreCase(String query);

    List<AdventureEntity> findAllByCreator(UserEntity creator);

    List<AdventureEntity> findAllByCreatorKeycloakSubAndStatus(String sub, String status);

    List<AdventureEntity> findAllByIdInAndStatus(java.util.Collection<Long> ids, String status);

    long countByCreatorKeycloakSubAndStatus(String sub, String status);

    List<AdventureEntity> findByStatus(String status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<AdventureEntity> findTop3ByStatusOrderByIdAsc(String pending);

    interface SearchMatch {
        AdventureEntity getAdventure();
        Double getAverageDuration();
    }

    String AVERAGE_DURATION = """
        coalesce((select avg(completion.durationSec) from CompletedAdventureEntity completion
                  where completion.adventure = adventure and completion.durationSec > 0),
                 adventure.averageTimeInSeconds)
        """;

    String SEARCH_CONDITIONS = """
        from AdventureEntity adventure
        where adventure.status = 'PUBLIC'
          and (:difficulty is null or adventure.difficulty = :difficulty)
          and (:minRating is null or adventure.averageRating >= :minRating)
          and (:maxDistanceMeters is null or adventure.totalDistance <= :maxDistanceMeters)
          and (:maxDurationSeconds is null or
        """ + AVERAGE_DURATION + """
               between 1 and :maxDurationSeconds)
          and (:query = '' or lower(adventure.title) like lower(concat('%', :query, '%')) escape '\\')
          and exists (
              select station.id from StationEntity station
              where station.adventure = adventure
                and station.latitude is not null and station.longitude is not null
                and station.seqNumber = 1
          )
        """;

    @Query(value = "select adventure as adventure, " + AVERAGE_DURATION + " as averageDuration, "
            + "coalesce(adventure.averageRating, 0.0) as ratingOrder, "
            + "case when coalesce(adventure.totalDistance, 0.0) <= 0 then 1 else 0 end as missingDistance "
            + SEARCH_CONDITIONS,
           countQuery = "select count(adventure) " + SEARCH_CONDITIONS)
    Page<SearchMatch> searchPublicWithLocation(@Param("query") String query,
                                                    @Param("difficulty") Difficulty difficulty,
                                                    @Param("minRating") Double minRating,
                                                    @Param("maxDistanceMeters") Double maxDistanceMeters,
                                                    @Param("maxDurationSeconds") Integer maxDurationSeconds,
                                                    Pageable pageable);

}
//asddd
