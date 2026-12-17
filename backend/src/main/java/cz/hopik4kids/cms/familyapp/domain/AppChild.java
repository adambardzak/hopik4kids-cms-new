package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * Child in the mobile app: nickname, avatar and school only. Never a name, birth date or personal id.
 * {@code schoolId} null = doesn't attend a kindergarten or school (or the parent didn't say).
 */
@Entity
@Table(name = "app_child")
public class AppChild extends BaseEntity {

    @Column(name = "family_id", nullable = false)
    private String familyId;

    @Column(nullable = false, length = 24)
    private String nickname;

    @Column(nullable = false, length = 64)
    private String avatar;

    @Column(name = "school_id")
    private String schoolId;

    public String getFamilyId() {
        return familyId;
    }

    public void setFamilyId(String familyId) {
        this.familyId = familyId;
    }

    public String getNickname() {
        return nickname;
    }

    public void setNickname(String nickname) {
        this.nickname = nickname;
    }

    public String getAvatar() {
        return avatar;
    }

    public void setAvatar(String avatar) {
        this.avatar = avatar;
    }

    public String getSchoolId() {
        return schoolId;
    }

    public void setSchoolId(String schoolId) {
        this.schoolId = schoolId;
    }
}
