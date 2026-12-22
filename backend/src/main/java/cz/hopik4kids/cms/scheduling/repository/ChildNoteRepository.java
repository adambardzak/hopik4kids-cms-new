package cz.hopik4kids.cms.scheduling.repository;

import cz.hopik4kids.cms.scheduling.domain.ChildNote;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ChildNoteRepository extends JpaRepository<ChildNote, String> {

    @Query("select n from ChildNote n where n.childId = :childId order by n.createdAt desc")
    List<ChildNote> findByChild(@Param("childId") String childId);

    /** Everything recorded for the children of one program (counts per child + stars of one lesson). */
    @Query("select n from ChildNote n where n.childId in :childIds")
    List<ChildNote> findByChildIds(@Param("childIds") Collection<String> childIds);

    @Query("select n from ChildNote n where n.programId = :programId and n.lessonDate = :date and n.kind = 'STAR'")
    List<ChildNote> findStars(@Param("programId") String programId, @Param("date") LocalDate date);

    @Query("select n from ChildNote n where n.childId = :childId and n.programId = :programId "
            + "and n.lessonDate = :date and n.kind = 'STAR'")
    Optional<ChildNote> findStar(@Param("childId") String childId, @Param("programId") String programId,
                                 @Param("date") LocalDate date);

    @Query("select n from ChildNote n where n.programId = :programId")
    List<ChildNote> findByProgram(@Param("programId") String programId);
}
