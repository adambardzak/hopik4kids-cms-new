package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Partner that provides rewards or backs a challenge. Logo is a {@code media} row. */
@Entity
@Table(name = "sponsor")
public class Sponsor extends BaseEntity {

    @Column(nullable = false, length = 200)
    private String name;

    @Column(name = "logo_media_id")
    private String logoMediaId;

    @Column(name = "website_url", length = 500)
    private String websiteUrl;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getLogoMediaId() {
        return logoMediaId;
    }

    public void setLogoMediaId(String logoMediaId) {
        this.logoMediaId = logoMediaId;
    }

    public String getWebsiteUrl() {
        return websiteUrl;
    }

    public void setWebsiteUrl(String websiteUrl) {
        this.websiteUrl = websiteUrl;
    }
}
