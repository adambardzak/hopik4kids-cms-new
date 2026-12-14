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

    List<DailyActivity> findByFamilyIdAndDateIn(String familyId, Collection<LocalDate> dates);

    List<DailyActivity> findByFamilyIdAndDateBetweenOrderByDateAsc(String familyId, LocalDate from, LocalDate to);

    @Modifying
    @Query("delete from DailyActivity d where d.familyId = :familyId")
    void deleteAllByFamilyId(@Param("familyId") String familyId);
}
