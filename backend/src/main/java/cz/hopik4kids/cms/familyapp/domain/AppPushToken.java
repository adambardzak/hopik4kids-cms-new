package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Expo push token of a parent's device. */
@Entity
@Table(name = "app_push_token")
public class AppPushToken extends BaseEntity {

    @Column(name = "parent_id", nullable = false)
    private String parentId;

    @Column(nullable = false, unique = true)
    private String token;

    @Column(nullable = false, length = 20)
    private String platform;

    public String getParentId() {
        return parentId;
    }

    public void setParentId(String parentId) {
        this.parentId = parentId;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public String getPlatform() {
        return platform;
    }

    public void setPlatform(String platform) {
        this.platform = platform;
    }
}
