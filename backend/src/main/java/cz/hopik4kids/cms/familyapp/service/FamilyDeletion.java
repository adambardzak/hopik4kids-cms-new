package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.AppParent;
import cz.hopik4kids.cms.familyapp.domain.Redemption;
import cz.hopik4kids.cms.familyapp.domain.RedemptionStatus;
import cz.hopik4kids.cms.familyapp.repository.AppChildRepository;
import cz.hopik4kids.cms.familyapp.repository.AppFamilyRepository;
import cz.hopik4kids.cms.familyapp.repository.AppLoginCodeRepository;
import cz.hopik4kids.cms.familyapp.repository.AppParentRepository;
import cz.hopik4kids.cms.familyapp.repository.AppPushTokenRepository;
import cz.hopik4kids.cms.familyapp.repository.AppSessionRepository;
import cz.hopik4kids.cms.familyapp.repository.ChallengeProgressRepository;
import cz.hopik4kids.cms.familyapp.repository.DailyActivityRepository;
import cz.hopik4kids.cms.familyapp.repository.PointsLedgerRepository;
import cz.hopik4kids.cms.familyapp.repository.RedemptionRepository;
import cz.hopik4kids.cms.familyapp.repository.RewardRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Removes family-app data (docs/family-app.md §4.6). Used by account deletion and the admin. */
@Service
public class FamilyDeletion {

    private final AppFamilyRepository families;
    private final AppParentRepository parents;
    private final AppChildRepository children;
    private final AppSessionRepository sessions;
    private final AppPushTokenRepository pushTokens;
    private final AppLoginCodeRepository loginCodes;
    private final ChallengeProgressRepository progress;
    private final DailyActivityRepository activity;
    private final PointsLedgerRepository ledger;
    private final RedemptionRepository redemptions;
    private final RewardRepository rewards;
    private final CrewService crews;

    public FamilyDeletion(AppFamilyRepository families, AppParentRepository parents, AppChildRepository children,
                          AppSessionRepository sessions, AppPushTokenRepository pushTokens,
                          AppLoginCodeRepository loginCodes, ChallengeProgressRepository progress,
                          DailyActivityRepository activity, PointsLedgerRepository ledger,
                          RedemptionRepository redemptions, RewardRepository rewards, CrewService crews) {
        this.families = families;
        this.parents = parents;
        this.children = children;
        this.sessions = sessions;
        this.pushTokens = pushTokens;
        this.loginCodes = loginCodes;
        this.progress = progress;
        this.activity = activity;
        this.ledger = ledger;
        this.redemptions = redemptions;
        this.rewards = rewards;
        this.crews = crews;
    }

    /** Parent with sessions, push tokens and pending codes. Returns true if the family was left empty and deleted. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean deleteParent(AppParent parent) {
        sessions.deleteByParentId(parent.getId());
        pushTokens.deleteByParentId(parent.getId());
        loginCodes.deleteByEmail(parent.getEmail());
        parents.delete(parent);
        parents.flush();
        if (parents.countByFamilyId(parent.getFamilyId()) == 0) {
            deleteFamilyData(parent.getFamilyId());
            return true;
        }
        return false;
    }

    /** Whole family: every parent, then crew membership, children, progress, activity, ledger and the family itself. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteFamily(String familyId) {
        for (AppParent p : parents.findByFamilyIdOrderByCreatedAtAsc(familyId)) {
            sessions.deleteByParentId(p.getId());
            pushTokens.deleteByParentId(p.getId());
            loginCodes.deleteByEmail(p.getEmail());
            parents.delete(p);
        }
        parents.flush();
        deleteFamilyData(familyId);
    }

    /**
     * Redemptions stay for accounting (which reward and code went out, when, for how many points) but
     * lose the link to the family (privacy page: "bez vazby na vaši osobu"). Unclaimed physical rewards
     * expire (§4.6) and go back to stock; no refund, the ledger is deleted with the family.
     */
    private void anonymiseRedemptions(String familyId) {
        for (Redemption r : redemptions.findByFamilyIdOrderByCreatedAtDesc(familyId)) {
            if (r.getStatus() == RedemptionStatus.PENDING_PICKUP) {
                r.setStatus(RedemptionStatus.EXPIRED);
                rewards.lockById(r.getRewardId()).ifPresent(reward -> {
                    if (reward.getStockLeft() != null) {
                        reward.setStockLeft(reward.getStockLeft() + 1);
                        rewards.save(reward);
                    }
                });
            }
            r.setFamilyId(null);
            r.setPickupToken(null);
            r.setPickupTokenHash(null);
            r.setPickupCode(null);
            r.setPickupCodeHash(null);
            redemptions.save(r);
        }
        redemptions.flush();
    }

    /** Leaves the crew first (ownership passes on, an empty crew is deleted), then the family's data. */
    private void deleteFamilyData(String familyId) {
        crews.removeFamily(familyId);
        children.deleteByFamilyId(familyId);
        children.flush();
        progress.deleteAllByFamilyId(familyId);
        activity.deleteAllByFamilyId(familyId);
        anonymiseRedemptions(familyId);
        ledger.deleteAllByFamilyId(familyId);
        families.deleteById(familyId);
        families.flush();
    }
}
