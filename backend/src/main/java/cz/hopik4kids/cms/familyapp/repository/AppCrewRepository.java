package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.AppCrew;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AppCrewRepository extends JpaRepository<AppCrew, String> {

    /** Row lock: joins, leaves and kicks of one crew run one after another (the 30-family cap holds). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from AppCrew c where c.id = :id")
    Optional<AppCrew> lockById(@Param("id") String id);

    Optional<AppCrew> findByInviteCode(String inviteCode);

    boolean existsByInviteCode(String inviteCode);

    List<AppCrew> findAllByOrderByCreatedAtDesc();
}
