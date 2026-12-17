package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/** What a profile's Hopík wears in one slot. */
@Entity
@Table(name = "profile_outfit")
public class ProfileOutfit extends BaseEntity {

    @Column(name = "profile_id", nullable = false)
    private String profileId;

    @Enumerated(EnumType.STRING)
    @Column(name = "slot", nullable = false, length = 10)
    private WardrobeSlot slot;

    @Column(name = "item_key", nullable = false, length = 40)
    private String itemKey;

    public String getProfileId() {
        return profileId;
    }

    public void setProfileId(String profileId) {
        this.profileId = profileId;
    }

    public WardrobeSlot getSlot() {
        return slot;
    }

    public void setSlot(WardrobeSlot slot) {
        this.slot = slot;
    }

    public String getItemKey() {
        return itemKey;
    }

    public void setItemKey(String itemKey) {
        this.itemKey = itemKey;
    }
}
