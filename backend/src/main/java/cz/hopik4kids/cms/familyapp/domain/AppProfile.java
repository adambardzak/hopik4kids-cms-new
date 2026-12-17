package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Who moves (docs/app-v2.md §1): the adult profile of a parent, or a kindergarten/school child.
 * Children: nickname, avatar and school only (GDPR). XP and level are kept in sync by {@code XpService}.
 */
@Entity
@Table(name = "app_profile")
public class AppProfile extends BaseEntity {

    @Column(name = "family_id", nullable = false)
    private String familyId;

    /** Adult only: the parent whose profile it is (one per parent). */
    @Column(name = "parent_id")
    private String parentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 16)
    private ProfileKind kind;

    @Column(nullable = false, length = 24)
    private String nickname;

    @Column(nullable = false, length = 64)
    private String avatar;

    /** Kindergarten for KINDERGARTEN, primary school for SCHOOL, null for adults (and v1 children without one). */
    @Column(name = "school_id")
    private String schoolId;

    @Column(nullable = false)
    private int xp;

    @Column(nullable = false)
    private int level = 1;

    /** Reserved (docs/app-v2.md §2); profiles are deleted, not archived. */
    @Column(name = "archived_at")
    private Instant archivedAt;

    public String getFamilyId() {
        return familyId;
    }

    public void setFamilyId(String familyId) {
        this.familyId = familyId;
    }

    public String getParentId() {
        return parentId;
    }

    public void setParentId(String parentId) {
        this.parentId = parentId;
    }

    public ProfileKind getKind() {
        return kind;
    }

    public void setKind(ProfileKind kind) {
        this.kind = kind;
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

    public int getXp() {
        return xp;
    }

    public void setXp(int xp) {
        this.xp = xp;
    }

    public int getLevel() {
        return level;
    }

    public void setLevel(int level) {
        this.level = level;
    }

    public Instant getArchivedAt() {
        return archivedAt;
    }

    public void setArchivedAt(Instant archivedAt) {
        this.archivedAt = archivedAt;
    }
}
