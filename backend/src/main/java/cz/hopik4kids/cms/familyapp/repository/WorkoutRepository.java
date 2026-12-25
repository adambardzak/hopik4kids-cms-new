package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.Workout;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface WorkoutRepository extends JpaRepository<Workout, String>, JpaSpecificationExecutor<Workout> {

    /** Import dedup: external ids the household already has, deleted ones included. */
    @Query("select w.externalId from Workout w where w.familyId = :familyId and w.externalId in :ids")
    List<String> findExistingExternalIds(@Param("familyId") String familyId, @Param("ids") Collection<String> ids);

    /** "Moje tréninky": the household's workouts, newest first, before the cursor. */
    @Query("select w from Workout w where w.familyId = :familyId and w.deletedAt is null"
            + " and w.startedAt < :before order by w.startedAt desc, w.id desc")
    List<Workout> findHousehold(@Param("familyId") String familyId, @Param("before") Instant before, Pageable page);

    /** The workouts a profile took part in, newest first, before the cursor. */
    @Query("select w from Workout w where w.deletedAt is null and w.startedAt < :before and exists"
            + " (select p.id from WorkoutParticipant p where p.workoutId = w.id and p.profileId = :profileId)"
            + " order by w.startedAt desc, w.id desc")
    List<Workout> findOfProfile(@Param("profileId") String profileId, @Param("before") Instant before, Pageable page);

    /** Feed: the household's own workouts and those with a participant among {@code profileIds}. */
    @Query("select w from Workout w where w.deletedAt is null and w.startedAt < :before and (w.familyId = :familyId"
            + " or exists (select p.id from WorkoutParticipant p where p.workoutId = w.id and p.profileId in :profileIds))"
            + " order by w.startedAt desc, w.id desc")
    List<Workout> findFeed(@Param("familyId") String familyId, @Param("profileIds") Collection<String> profileIds,
                           @Param("before") Instant before, Pageable page);

    /** Not deleted workouts of a profile starting in {@code [from, to)} (challenges, daily XP cap). */
    @Query("select w from Workout w where w.deletedAt is null and w.startedAt >= :from and w.startedAt < :to and exists"
            + " (select p.id from WorkoutParticipant p where p.workoutId = w.id and p.profileId = :profileId)"
            + " order by w.startedAt, w.id")
    List<Workout> findOfProfileBetween(@Param("profileId") String profileId, @Param("from") Instant from,
                                       @Param("to") Instant to);

    long countByDeletedAtIsNullAndStartedAtGreaterThanEqualAndStartedAtLessThan(Instant from, Instant to);

    long countByFamilyIdAndDeletedAtIsNull(String familyId);

    Page<Workout> findByFamilyIdOrderByStartedAtDesc(String familyId, Pageable page);

    List<Workout> findByFamilyId(String familyId);

    /**
     * Before a household joins another: its imports the other household has too (same Health record) lose the
     * Health id, so the unique (household, external id) holds. Practically never happens.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Workout w set w.externalId = null where w.familyId = :from and w.externalId in"
            + " (select x.externalId from Workout x where x.familyId = :to)")
    void clearExternalIdsTakenIn(@Param("from") String from, @Param("to") String to);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Workout w set w.familyId = :to where w.familyId = :from")
    void moveFamily(@Param("from") String from, @Param("to") String to);

    /** A parent leaves: the workouts only their profile took part in go with them; shared ones stay. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Workout w set w.familyId = :to where w.familyId = :from"
            + " and exists (select p.id from WorkoutParticipant p where p.workoutId = w.id and p.profileId = :profileId)"
            + " and not exists (select p.id from WorkoutParticipant p where p.workoutId = w.id and p.profileId <> :profileId)")
    void moveOnlyOfProfile(@Param("from") String from, @Param("profileId") String profileId, @Param("to") String to);

    @Modifying
    @Query("delete from Workout w where w.familyId = :familyId")
    void deleteAllByFamilyId(@Param("familyId") String familyId);
}
