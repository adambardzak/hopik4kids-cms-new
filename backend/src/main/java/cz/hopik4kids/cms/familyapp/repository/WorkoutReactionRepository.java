package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.ReactionKind;
import cz.hopik4kids.cms.familyapp.domain.WorkoutReaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface WorkoutReactionRepository extends JpaRepository<WorkoutReaction, String> {

    List<WorkoutReaction> findByWorkoutIdIn(Collection<String> workoutIds);

    boolean existsByWorkoutIdAndProfileIdAndKind(String workoutId, String profileId, ReactionKind kind);

    @Modifying
    @Query("delete from WorkoutReaction r where r.workoutId = :workoutId and r.profileId = :profileId and r.kind = :kind")
    int deleteOne(@Param("workoutId") String workoutId, @Param("profileId") String profileId,
                  @Param("kind") ReactionKind kind);
}
