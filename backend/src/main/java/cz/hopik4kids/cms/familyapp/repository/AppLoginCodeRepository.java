package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.AppLoginCode;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Optional;

public interface AppLoginCodeRepository extends JpaRepository<AppLoginCode, String> {

    /** The latest code (row-locked so a code can't be used twice concurrently) sent to the e-mail; older codes are deleted when a new one is issued. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<AppLoginCode> findFirstByEmailOrderByCreatedAtDesc(String email);

    void deleteByEmail(String email);
}
