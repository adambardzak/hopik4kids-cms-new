package cz.hopik4kids.cms.registrations.repository;

import cz.hopik4kids.cms.registrations.domain.PaymentStatus;
import cz.hopik4kids.cms.registrations.domain.Registration;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface RegistrationRepository extends JpaRepository<Registration, String> {

    /**
     * Admin listing with optional filters (prd §5.2b, §6.3). Fetches child+parent+program to
     * avoid N+1 and to allow personalId decryption inside the transaction. Optional case-insensitive
     * fulltext over child name, parent name and parent email.
     * {@code scope}: current (running programs), past (ended or archived - last season) or all;
     * ignored when a single program is asked for.
     */
    @Query("""
            select r from Registration r
            join fetch r.child c
            join fetch c.parent pa
            join fetch r.program p
            where (:programId is null or p.id = :programId)
              and (:paymentStatus is null or r.paymentStatus = :paymentStatus)
              and (
                :programId is not null
                or :scope = 'all'
                or (:scope = 'past' and (
                      p.status = cz.hopik4kids.cms.core.domain.ProgramStatus.ARCHIVED
                      or coalesce(p.validTo, p.endDate) < :today))
                or (:scope = 'current'
                      and p.status <> cz.hopik4kids.cms.core.domain.ProgramStatus.ARCHIVED
                      and (coalesce(p.validTo, p.endDate) is null or coalesce(p.validTo, p.endDate) >= :today))
              )
              and (
                :q is null
                or lower(c.fullName) like lower(concat('%', cast(:q as string), '%'))
                or lower(pa.name) like lower(concat('%', cast(:q as string), '%'))
                or lower(pa.email) like lower(concat('%', cast(:q as string), '%'))
              )
            order by r.createdAt desc
            """)
    List<Registration> findForAdmin(@Param("programId") String programId,
                                    @Param("paymentStatus") PaymentStatus paymentStatus,
                                    @Param("q") String q,
                                    @Param("scope") String scope,
                                    @Param("today") java.time.LocalDate today);

    // --- dashboard metrics (prd §6A.1) ---

    /** Active registrations created on/after the given instant. */
    long countByStatusAndCreatedAtGreaterThanEqual(
            cz.hopik4kids.cms.registrations.domain.RegistrationStatus status, Instant since);

    long countByStatus(cz.hopik4kids.cms.registrations.domain.RegistrationStatus status);

    /** Sum of priceSnapshot over active registrations with the given payment status. */
    @Query("""
            select coalesce(sum(r.priceSnapshot), 0) from Registration r
            where r.status = cz.hopik4kids.cms.registrations.domain.RegistrationStatus.ACTIVE
              and r.paymentStatus = :paymentStatus
            """)
    long sumPriceByPaymentStatus(@Param("paymentStatus") PaymentStatus paymentStatus);

    /** Sum of priceSnapshot over active registrations whose payment status is in the given set. */
    @Query("""
            select coalesce(sum(r.priceSnapshot), 0) from Registration r
            where r.status = cz.hopik4kids.cms.registrations.domain.RegistrationStatus.ACTIVE
              and r.paymentStatus in :paymentStatuses
            """)
    long sumPriceByPaymentStatusIn(@Param("paymentStatuses") java.util.List<PaymentStatus> paymentStatuses);

    /** Count of active registrations with the given payment status. */
    @Query("""
            select count(r) from Registration r
            where r.status = cz.hopik4kids.cms.registrations.domain.RegistrationStatus.ACTIVE
              and r.paymentStatus = :paymentStatus
            """)
    long countActiveByPaymentStatus(@Param("paymentStatus") PaymentStatus paymentStatus);

    /** Count of active registrations whose payment status is in the given set. */
    @Query("""
            select count(r) from Registration r
            where r.status = cz.hopik4kids.cms.registrations.domain.RegistrationStatus.ACTIVE
              and r.paymentStatus in :paymentStatuses
            """)
    long countActiveByPaymentStatusIn(@Param("paymentStatuses") java.util.List<PaymentStatus> paymentStatuses);

    /** Registrations with a media consent flag (active only). */
    @Query("""
            select count(r) from Registration r
            where r.status = cz.hopik4kids.cms.registrations.domain.RegistrationStatus.ACTIVE
              and r.consentMedia = :consent
            """)
    long countActiveByConsentMedia(@Param("consent") boolean consent);

    /** Active registrations of a program with child fetched (for the attendance roster). */
    @Query("""
            select r from Registration r
            join fetch r.child c
            where r.program.id = :programId
              and r.status = cz.hopik4kids.cms.registrations.domain.RegistrationStatus.ACTIVE
            order by c.fullName
            """)
    List<Registration> findActiveWithChildByProgram(@Param("programId") String programId);

    long countByProgramId(String programId);

    long countByProgramIdAndStatus(String programId,
            cz.hopik4kids.cms.registrations.domain.RegistrationStatus status);

    List<Registration> findByProgramId(String programId);

    /** Distinct parent emails of active registrations in the given programs (for bulk email, prd §6A.3). */
    @Query("""
            select distinct pa.email from Registration r
            join r.child c
            join c.parent pa
            where r.program.id in :programIds
              and r.status = cz.hopik4kids.cms.registrations.domain.RegistrationStatus.ACTIVE
              and pa.email is not null
            """)
    List<String> findParentEmailsByPrograms(@Param("programIds") java.util.Collection<String> programIds);

    /** Distinct parent emails of all active registrations (bulk email to everyone). */
    @Query("""
            select distinct pa.email from Registration r
            join r.child c
            join c.parent pa
            where r.status = cz.hopik4kids.cms.registrations.domain.RegistrationStatus.ACTIVE
              and pa.email is not null
            """)
    List<String> findAllParentEmails();

    /** Active registrations of one child with the child fetched (name lookup for the child's record). */
    @Query("""
            select r from Registration r join fetch r.child c
            where c.id = :childId
              and r.status = cz.hopik4kids.cms.registrations.domain.RegistrationStatus.ACTIVE
            """)
    List<Registration> findActiveWithChildByChild(@Param("childId") String childId);

    /** Whether the child has an active registration in any of the given programs (trainer-scoped access). */
    @Query("""
            select count(r) > 0 from Registration r
            where r.child.id = :childId and r.program.id in :programIds
              and r.status = cz.hopik4kids.cms.registrations.domain.RegistrationStatus.ACTIVE
            """)
    boolean existsActiveChildInPrograms(@Param("childId") String childId,
                                        @Param("programIds") java.util.Collection<String> programIds);

    /** All active registrations with child+parent+program fetched (marketing/retention analysis). */
    @Query("""
            select r from Registration r
            join fetch r.child c
            join fetch c.parent
            join fetch r.program p
            where r.status = cz.hopik4kids.cms.registrations.domain.RegistrationStatus.ACTIVE
            """)
    List<Registration> findAllActiveWithDetails();

    /** Source distribution over active registrations. */
    @Query("""
            select coalesce(r.source, ''), count(r) from Registration r
            where r.status = cz.hopik4kids.cms.registrations.domain.RegistrationStatus.ACTIVE
            group by coalesce(r.source, '')
            """)
    List<Object[]> countBySource();
}
