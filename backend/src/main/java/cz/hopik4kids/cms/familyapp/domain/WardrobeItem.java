package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/** Clothes or accessory for Hopík (docs/app-v2.md §6). The app draws it by {@code key}. */
@Entity
@Table(name = "wardrobe_item")
public class WardrobeItem extends BaseEntity {

    /** Stable; never changes once created. */
    @Column(nullable = false, length = 40, unique = true, updatable = false)
    private String key;

    @Enumerated(EnumType.STRING)
    @Column(name = "slot", nullable = false, length = 10)
    private WardrobeSlot slot;

    @Column(nullable = false, length = 60)
    private String name;

    @Column(name = "unlock_level", nullable = false)
    private int unlockLevel;

    @Column(nullable = false)
    private boolean active = true;

    public String getKey() {
        return key;
    }

    public void setKey(String key) {
        this.key = key;
    }

    public WardrobeSlot getSlot() {
        return slot;
    }

    public void setSlot(WardrobeSlot slot) {
        this.slot = slot;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public int getUnlockLevel() {
        return unlockLevel;
    }

    public void setUnlockLevel(int unlockLevel) {
        this.unlockLevel = unlockLevel;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}
