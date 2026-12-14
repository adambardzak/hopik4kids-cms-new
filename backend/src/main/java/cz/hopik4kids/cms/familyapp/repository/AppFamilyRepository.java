package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.AppFamily;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppFamilyRepository extends JpaRepository<AppFamily, String> {
}
