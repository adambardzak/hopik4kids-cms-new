package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.WardrobeItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WardrobeItemRepository extends JpaRepository<WardrobeItem, String> {

    List<WardrobeItem> findByActiveTrueOrderByUnlockLevelAscKeyAsc();

    List<WardrobeItem> findAllByOrderByUnlockLevelAscKeyAsc();

    Optional<WardrobeItem> findByKey(String key);

    boolean existsByKey(String key);
}
