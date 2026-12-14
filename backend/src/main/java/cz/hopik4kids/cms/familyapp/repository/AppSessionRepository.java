package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.AppSession;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AppSessionRepository extends JpaRepository<AppSession, String> {

    Optional<AppSession> findByTokenHash(String tokenHash);

    void deleteByParentId(String parentId);
}
