package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Family in the mobile app. Points, progress and redemptions belong to the family (docs/family-app.md §3). */
@Entity
@Table(name = "app_family")
public class AppFamily extends BaseEntity {

    @Column(name = "leaderboard_opt_in", nullable = false)
    private boolean leaderboardOptIn;

    @Column(name = "public_nickname", length = 40)
    private String publicNickname;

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
}
