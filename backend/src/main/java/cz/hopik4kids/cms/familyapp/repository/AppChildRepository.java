package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.AppChild;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AppChildRepository extends JpaRepository<AppChild, String> {

    List<AppChild> findByFamilyIdOrderByCreatedAtAsc(String familyId);

    Optional<AppChild> findByIdAndFamilyId(String id, String familyId);

    long countByFamilyId(String familyId);

    long countByClassId(String classId);

    void deleteByFamilyId(String familyId);
}
