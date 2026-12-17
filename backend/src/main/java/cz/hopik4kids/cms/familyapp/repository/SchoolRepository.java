package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.School;
import cz.hopik4kids.cms.familyapp.domain.SchoolKind;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SchoolRepository extends JpaRepository<School, String> {

    List<School> findByCityKeyAndActiveTrue(String cityKey);

    long countByKindAndActiveTrue(SchoolKind kind);

    long countByActiveFalse();
}
