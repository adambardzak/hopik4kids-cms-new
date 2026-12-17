package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.AppCrewMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AppCrewMemberRepository extends JpaRepository<AppCrewMember, String> {

    /** The profile's crews, the one it joined first first. */
    List<AppCrewMember> findByProfileIdOrderByCreatedAtAscIdAsc(String profileId);

    Optional<AppCrewMember> findByCrewIdAndProfileId(String crewId, String profileId);

    /** Oldest member first: the order ownership passes in. */
    List<AppCrewMember> findByCrewIdOrderByCreatedAtAscIdAsc(String crewId);

    long countByCrewId(String crewId);

    long countByProfileId(String profileId);

    /** Admin "Přehled": profiles in at least one crew. */
    @Query("select count(distinct m.profileId) from AppCrewMember m")
    long countDistinctProfiles();

    List<AppCrewMember> findByProfileIdIn(Collection<String> profileIds);

    /** Profiles that share a crew with any of {@code profileIds} (themselves included). */
    @Query("select distinct o.profileId from AppCrewMember o where o.crewId in"
            + " (select m.crewId from AppCrewMember m where m.profileId in :profileIds)")
    List<String> findCrewmates(@Param("profileIds") Collection<String> profileIds);
}
