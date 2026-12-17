package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.SubscriptionEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SubscriptionEventRepository extends JpaRepository<SubscriptionEvent, String> {

    boolean existsByEventId(String eventId);

    Optional<SubscriptionEvent> findByEventId(String eventId);

    /** Admin family detail: the latest store events. */
    List<SubscriptionEvent> findTop10ByFamilyIdOrderByReceivedAtDesc(String familyId);
}
