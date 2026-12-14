package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.AppPushToken;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AppPushTokenRepository extends JpaRepository<AppPushToken, String> {

    Optional<AppPushToken> findByToken(String token);

    void deleteByParentId(String parentId);
}
