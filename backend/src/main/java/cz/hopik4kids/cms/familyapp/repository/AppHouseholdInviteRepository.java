package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.AppHouseholdInvite;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AppHouseholdInviteRepository extends JpaRepository<AppHouseholdInvite, String> {

    Optional<AppHouseholdInvite> findByCode(String code);

    boolean existsByCode(String code);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from AppHouseholdInvite i where i.familyId = :familyId")
    void deleteByFamilyId(@Param("familyId") String familyId);
}
