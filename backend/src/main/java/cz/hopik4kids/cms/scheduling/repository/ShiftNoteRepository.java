package cz.hopik4kids.cms.scheduling.repository;

import cz.hopik4kids.cms.scheduling.domain.ShiftNote;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface ShiftNoteRepository extends JpaRepository<ShiftNote, String> {

    @Query("select n from ShiftNote n where n.lessonDate between :from and :to order by n.createdAt")
    List<ShiftNote> findInRange(@Param("from") LocalDate from, @Param("to") LocalDate to);
}
