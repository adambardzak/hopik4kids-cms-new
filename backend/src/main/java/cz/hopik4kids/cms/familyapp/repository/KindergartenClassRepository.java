package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.KindergartenClass;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface KindergartenClassRepository extends JpaRepository<KindergartenClass, String> {

    List<KindergartenClass> findByLocationIdOrderByNameAsc(String locationId);

    List<KindergartenClass> findByLocationIdAndActiveTrueOrderByNameAsc(String locationId);

    boolean existsByLocationIdAndNameIgnoreCase(String locationId, String name);

    boolean existsByLocationIdAndNameIgnoreCaseAndIdNot(String locationId, String name, String id);
}
