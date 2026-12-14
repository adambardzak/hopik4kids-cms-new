package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.AppFamily;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AppFamilyRepository extends JpaRepository<AppFamily, String> {

    /**
     * Row lock on the family. Everything that evaluates challenges or awards points takes it first,
     * so concurrent uploads of one family run one after another (no double award, cap holds).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from AppFamily f where f.id = :id")
    Optional<AppFamily> lockById(@Param("id") String id);
}
