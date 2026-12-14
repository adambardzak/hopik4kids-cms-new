package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.AppPushToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AppPushTokenRepository extends JpaRepository<AppPushToken, String> {

    Optional<AppPushToken> findByToken(String token);

    void deleteByParentId(String parentId);

    @Modifying
    @Query("delete from AppPushToken t where t.token = :token")
    void deleteByToken(@Param("token") String token);

    @Query("select t from AppPushToken t where t.parentId in"
            + " (select p.id from AppParent p where p.familyId = :familyId)")
    List<AppPushToken> findByFamilyId(@Param("familyId") String familyId);
}
