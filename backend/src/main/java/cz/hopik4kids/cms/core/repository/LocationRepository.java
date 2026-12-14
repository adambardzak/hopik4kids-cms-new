package cz.hopik4kids.cms.core.repository;

import cz.hopik4kids.cms.core.domain.Location;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LocationRepository extends JpaRepository<Location, String> {

    /** Kindergartens offered in the family app. */
    List<Location> findByInFamilyAppTrueOrderByCityAscNameAsc();
}
