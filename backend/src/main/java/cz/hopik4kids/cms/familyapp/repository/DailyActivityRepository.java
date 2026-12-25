package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.DailyActivity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface DailyActivityRepository extends JpaRepository<DailyActivity, String> {

    List<DailyActivity> findByParentIdAndDateIn(String parentId, Collection<LocalDate> dates);

    List<DailyActivity> findByParentIdAndDateBetweenOrderByDateAsc(String parentId, LocalDate from, LocalDate to);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update DailyActivity d set d.familyId = :to where d.familyId = :from")
    void moveFamily(@Param("from") String from, @Param("to") String to);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update DailyActivity d set d.familyId = :to where d.parentId = :parentId")
    void moveParent(@Param("parentId") String parentId, @Param("to") String to);

    @Modifying
    @Query("delete from DailyActivity d where d.familyId = :familyId")
    void deleteAllByFamilyId(@Param("familyId") String familyId);
}
