package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.WorkoutPhoto;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface WorkoutPhotoRepository extends JpaRepository<WorkoutPhoto, String> {

    List<WorkoutPhoto> findByWorkoutIdOrderByPositionAscIdAsc(String workoutId);

    List<WorkoutPhoto> findByWorkoutIdIn(Collection<String> workoutIds);

    Optional<WorkoutPhoto> findByIdAndWorkoutId(String id, String workoutId);

    long countByWorkoutIdAndRemovedAtIsNull(String workoutId);
}
