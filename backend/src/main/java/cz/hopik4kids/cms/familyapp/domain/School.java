package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/**
 * Teaching place of a kindergarten or primary school from the MŠMT register (docs/family-app.md §3).
 * {@code id} is the register's place id (p_izo). Written only by {@code SchoolImportService} (JDBC upsert);
 * read through JPA.
 */
@Entity
@Table(name = "school")
public class School extends BaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private SchoolKind kind;

    @Column(nullable = false, length = 16)
    private String izo;

    @Column(name = "red_izo", nullable = false, length = 16)
    private String redIzo;

    @Column(nullable = false)
    private String name;

    private String street;

    @Column(nullable = false, length = 120)
    private String city;

    @Column(nullable = false, length = 120)
    private String district;

    @Column(name = "city_key", nullable = false, length = 160)
    private String cityKey;

    @Column(name = "search_text", nullable = false, columnDefinition = "text")
    private String searchText;

    /** False once the place disappears from the register; children keep it. */
    @Column(nullable = false)
    private boolean active = true;

    public SchoolKind getKind() {
        return kind;
    }

    public String getIzo() {
        return izo;
    }

    public String getRedIzo() {
        return redIzo;
    }

    public String getName() {
        return name;
    }

    public String getStreet() {
        return street;
    }

    public String getCity() {
        return city;
    }

    public String getDistrict() {
        return district;
    }

    public String getCityKey() {
        return cityKey;
    }

    public String getSearchText() {
        return searchText;
    }

    public boolean isActive() {
        return active;
    }
}
