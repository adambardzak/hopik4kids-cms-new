package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.AppFamily;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface AppFamilyRepository extends JpaRepository<AppFamily, String> {

    /**
     * Row lock on the family. Everything that evaluates challenges or awards points takes it first,
     * so concurrent uploads of one family run one after another (no double award, cap holds).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from AppFamily f where f.id = :id")
    Optional<AppFamily> lockById(@Param("id") String id);

    Page<AppFamily> findAllByOrderByCreatedAtDesc(Pageable pageable);

    /** Admin search: a parent's e-mail contains {@code q} (LIKE-escaped by the caller), case-insensitive. */
    @Query(value = "select f from AppFamily f where exists (select p.id from AppParent p where p.familyId = f.id"
            + " and lower(p.email) like lower(concat('%', :q, '%')) escape '\\') order by f.createdAt desc",
            countQuery = "select count(f) from AppFamily f where exists (select p.id from AppParent p"
                    + " where p.familyId = f.id and lower(p.email) like lower(concat('%', :q, '%')) escape '\\')")
    Page<AppFamily> searchByParentEmail(@Param("q") String q, Pageable pageable);

    /** Admin "Přehled": families paid in the store until after {@code now}. */
    long countByPremiumStoreUntilAfter(Instant now);

    /** Admin "Přehled": families with free access granted in the admin until after {@code now}. */
    long countByPremiumManualUntilAfter(Instant now);
}
