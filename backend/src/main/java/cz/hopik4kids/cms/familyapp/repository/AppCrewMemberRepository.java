package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.AppCrewMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface AppCrewMemberRepository extends JpaRepository<AppCrewMember, String> {

    /** The family's crews, the one it joined first first. */
    List<AppCrewMember> findByFamilyIdOrderByCreatedAtAscIdAsc(String familyId);

    Optional<AppCrewMember> findByCrewIdAndFamilyId(String crewId, String familyId);

    /** Oldest member first: the order ownership passes in. */
    List<AppCrewMember> findByCrewIdOrderByCreatedAtAscIdAsc(String crewId);

    long countByCrewId(String crewId);

    long countByFamilyId(String familyId);

    /** Admin "Přehled": families in at least one crew. */
    @Query("select count(distinct m.familyId) from AppCrewMember m")
    long countDistinctFamilies();
}
