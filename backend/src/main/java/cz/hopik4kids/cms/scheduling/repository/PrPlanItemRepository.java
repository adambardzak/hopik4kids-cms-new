package cz.hopik4kids.cms.scheduling.repository;

import cz.hopik4kids.cms.scheduling.domain.PrPlanItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface PrPlanItemRepository extends JpaRepository<PrPlanItem, String> {

    @Query("select i from PrPlanItem i where i.planDate between :from and :to order by i.planDate, i.createdAt")
    List<PrPlanItem> findInRange(@Param("from") LocalDate from, @Param("to") LocalDate to);
}
