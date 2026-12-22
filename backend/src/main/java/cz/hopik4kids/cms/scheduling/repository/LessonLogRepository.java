package cz.hopik4kids.cms.scheduling.repository;

import cz.hopik4kids.cms.scheduling.domain.LessonLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface LessonLogRepository extends JpaRepository<LessonLog, String> {

    Optional<LessonLog> findByProgramIdAndLessonDate(String programId, LocalDate lessonDate);

    List<LessonLog> findByProgramId(String programId);
}
