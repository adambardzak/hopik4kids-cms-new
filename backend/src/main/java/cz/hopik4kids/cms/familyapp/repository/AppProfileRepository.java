package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.AppProfile;
import cz.hopik4kids.cms.familyapp.domain.ProfileKind;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AppProfileRepository extends JpaRepository<AppProfile, String> {

    /** The household's profiles, oldest first. */
    List<AppProfile> findByFamilyIdOrderByCreatedAtAscIdAsc(String familyId);

    Optional<AppProfile> findByIdAndFamilyId(String id, String familyId);

    Optional<AppProfile> findByParentId(String parentId);

    long countByFamilyId(String familyId);

    long countByFamilyIdAndKindNot(String familyId, ProfileKind kind);

    long countByKind(ProfileKind kind);

    List<AppProfile> findByFamilyIdIn(Collection<String> familyIds);

    /** A household joins another (docs/app-v2.md §3.9). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update AppProfile p set p.familyId = :to where p.familyId = :from")
    void moveFamily(@Param("from") String from, @Param("to") String to);

    /** Row lock: XP and level of one profile are recomputed one after another. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from AppProfile p where p.id = :id")
    Optional<AppProfile> lockById(@Param("id") String id);
}
