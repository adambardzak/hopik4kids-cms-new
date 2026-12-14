package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.AppParent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AppParentRepository extends JpaRepository<AppParent, String> {

    Optional<AppParent> findByEmail(String email);

    List<AppParent> findByFamilyIdOrderByCreatedAtAsc(String familyId);

    long countByFamilyId(String familyId);

    List<AppParent> findTop50ByEmailContainingOrderByEmailAsc(String emailPart);

    List<AppParent> findTop50ByOrderByCreatedAtDesc();
}
