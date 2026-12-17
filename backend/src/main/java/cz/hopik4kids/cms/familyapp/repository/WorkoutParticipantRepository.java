package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.WorkoutParticipant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface WorkoutParticipantRepository extends JpaRepository<WorkoutParticipant, String> {

    /** Oldest first = the order they were picked. */
    List<WorkoutParticipant> findByWorkoutIdOrderByCreatedAtAscIdAsc(String workoutId);

    List<WorkoutParticipant> findByWorkoutIdIn(Collection<String> workoutIds);

    List<WorkoutParticipant> findByProfileId(String profileId);

    long countByWorkoutId(String workoutId);

    /** XP from workouts that aren't deleted. */
    @Query("select coalesce(sum(p.xpAwarded), 0) from WorkoutParticipant p where p.profileId = :profileId"
            + " and exists (select w.id from Workout w where w.id = p.workoutId and w.deletedAt is null)")
    long sumXp(@Param("profileId") String profileId);

    /** XP from workouts that aren't deleted and started in {@code [from, to)}. */
    @Query("select coalesce(sum(p.xpAwarded), 0) from WorkoutParticipant p where p.profileId = :profileId"
            + " and exists (select w.id from Workout w where w.id = p.workoutId and w.deletedAt is null"
            + " and w.startedAt >= :from and w.startedAt < :to)")
    long sumXpBetween(@Param("profileId") String profileId, @Param("from") Instant from, @Param("to") Instant to);
}
