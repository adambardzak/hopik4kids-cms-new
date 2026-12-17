package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.SchoolImport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SchoolImportRepository extends JpaRepository<SchoolImport, String> {

    Optional<SchoolImport> findFirstByOrderByCreatedAtDesc();

    /** Last finished import that changed the table (for "last successful update" in the admin). */
    Optional<SchoolImport> findFirstByStatusOrderByCreatedAtDesc(String status);
}
