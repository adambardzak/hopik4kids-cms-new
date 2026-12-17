package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;

/** Family in the mobile app. Points, progress and redemptions belong to the family (docs/family-app.md §3). */
@Entity
@Table(name = "app_family")
public class AppFamily extends BaseEntity {

    @Column(name = "leaderboard_opt_in", nullable = false)
    private boolean leaderboardOptIn;

    @Column(name = "public_nickname", length = 40)
    private String publicNickname;

    /** Paid until (RevenueCat webhook). See {@code FamilyPremium} for the access rule. */
    @Column(name = "premium_store_until")
    private Instant premiumStoreUntil;

    /** Free access granted in the admin. */
    @Column(name = "premium_manual_until")
    private Instant premiumManualUntil;

    @Column(name = "premium_manual_note")
    private String premiumManualNote;

    public boolean isLeaderboardOptIn() {
        return leaderboardOptIn;
    }

    public void setLeaderboardOptIn(boolean leaderboardOptIn) {
        this.leaderboardOptIn = leaderboardOptIn;
    }

    public String getPublicNickname() {
        return publicNickname;
    }

    public void setPublicNickname(String publicNickname) {
        this.publicNickname = publicNickname;
    }

    public Instant getPremiumStoreUntil() {
        return premiumStoreUntil;
    }

    public void setPremiumStoreUntil(Instant premiumStoreUntil) {
        this.premiumStoreUntil = premiumStoreUntil;
    }

    public Instant getPremiumManualUntil() {
        return premiumManualUntil;
    }

    public void setPremiumManualUntil(Instant premiumManualUntil) {
        this.premiumManualUntil = premiumManualUntil;
    }

    public String getPremiumManualNote() {
        return premiumManualNote;
    }

    public void setPremiumManualNote(String premiumManualNote) {
        this.premiumManualNote = premiumManualNote;
    }
}
