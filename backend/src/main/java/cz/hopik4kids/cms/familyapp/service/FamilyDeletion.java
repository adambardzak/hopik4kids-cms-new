package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.AppParent;
import cz.hopik4kids.cms.familyapp.domain.AppProfile;
import cz.hopik4kids.cms.familyapp.domain.Redemption;
import cz.hopik4kids.cms.familyapp.domain.RedemptionStatus;
import cz.hopik4kids.cms.familyapp.domain.Workout;
import cz.hopik4kids.cms.familyapp.domain.WorkoutParticipant;
import cz.hopik4kids.cms.familyapp.domain.WorkoutPhoto;
import cz.hopik4kids.cms.familyapp.repository.AppFamilyRepository;
import cz.hopik4kids.cms.familyapp.repository.AppLoginCodeRepository;
import cz.hopik4kids.cms.familyapp.repository.AppParentRepository;
import cz.hopik4kids.cms.familyapp.repository.AppProfileRepository;
import cz.hopik4kids.cms.familyapp.repository.AppPushTokenRepository;
import cz.hopik4kids.cms.familyapp.repository.AppSessionRepository;
import cz.hopik4kids.cms.familyapp.repository.ContentReportRepository;
import cz.hopik4kids.cms.familyapp.repository.DailyActivityRepository;
import cz.hopik4kids.cms.familyapp.repository.RedemptionRepository;
import cz.hopik4kids.cms.familyapp.repository.RewardRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutParticipantRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutPhotoRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Removes family-app data (docs/family-app.md §4.6, docs/app-v2.md §3.6). Used by profile and account deletion
 * and the admin. The database cascades what hangs on a profile (points ledger, challenge progress, crew
 * membership, workout participation, reactions, outfit); this class handles what needs rules on top.
 */
@Service
public class FamilyDeletion {

    private final AppFamilyRepository families;
    private final AppParentRepository parents;
    private final AppProfileRepository profiles;
    private final AppSessionRepository sessions;
    private final AppPushTokenRepository pushTokens;
    private final AppLoginCodeRepository loginCodes;
    private final DailyActivityRepository activity;
    private final RedemptionRepository redemptions;
    private final RewardRepository rewards;
    private final CrewService crews;
    private final WorkoutRepository workouts;
    private final WorkoutParticipantRepository participants;
    private final WorkoutPhotoRepository photos;
    private final ContentReportRepository reports;
    private final WorkoutService workoutService;

    public FamilyDeletion(AppFamilyRepository families, AppParentRepository parents, AppProfileRepository profiles,
                          AppSessionRepository sessions, AppPushTokenRepository pushTokens,
                          AppLoginCodeRepository loginCodes, DailyActivityRepository activity,
                          RedemptionRepository redemptions, RewardRepository rewards, CrewService crews,
                          WorkoutRepository workouts, WorkoutParticipantRepository participants,
                          WorkoutPhotoRepository photos, ContentReportRepository reports,
                          WorkoutService workoutService) {
        this.families = families;
        this.parents = parents;
        this.profiles = profiles;
        this.sessions = sessions;
        this.pushTokens = pushTokens;
        this.loginCodes = loginCodes;
        this.activity = activity;
        this.redemptions = redemptions;
        this.rewards = rewards;
        this.crews = crews;
        this.workouts = workouts;
        this.participants = participants;
        this.photos = photos;
        this.reports = reports;
        this.workoutService = workoutService;
    }

    /**
     * One profile: leaves its crews (ownership passes on), then goes with everything cascading from it. A workout
     * left without participants is soft-deleted (stays deleted for import dedup). Redemptions stay with the
     * household. Caller holds the household lock.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteProfile(AppProfile profile) {
        crews.removeProfile(profile.getId());
        List<String> workoutIds = participants.findByProfileId(profile.getId()).stream()
                .map(WorkoutParticipant::getWorkoutId).toList();
        profiles.delete(profile);
        profiles.flush();
        Instant now = Instant.now();
        for (String id : workoutIds) {
            if (participants.countByWorkoutId(id) == 0) {
                workouts.findById(id).filter(w -> w.getDeletedAt() == null).ifPresent(w -> {
                    workoutService.forget(w);
                    w.setDeletedAt(now);
                    workouts.save(w);
                });
            }
        }
        workouts.flush();
    }

    /**
     * Parent with sessions, push tokens, pending codes, their adult profile, daily activity and the reports they
     * filed. Returns true if the household was left without a parent and deleted.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean deleteParent(AppParent parent) {
        removeParent(parent);
        parents.flush();
        if (parents.countByFamilyId(parent.getFamilyId()) == 0) {
            deleteFamilyData(parent.getFamilyId());
            return true;
        }
        return false;
    }

    /** Whole household: every parent, then its profiles, workouts, photos and the rest. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteFamily(String familyId) {
        for (AppParent p : parents.findByFamilyIdOrderByCreatedAtAsc(familyId)) {
            removeParent(p);
        }
        parents.flush();
        deleteFamilyData(familyId);
    }

    private void removeParent(AppParent parent) {
        sessions.deleteByParentId(parent.getId());
        pushTokens.deleteByParentId(parent.getId());
        loginCodes.deleteByEmail(parent.getEmail());
        reports.deleteFiledByParent(parent.getId());
        profiles.findByParentId(parent.getId()).ifPresent(this::deleteProfile);
        parents.delete(parent); // daily_activity of the parent cascades in the database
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
            r.setProfileId(null);
            r.setPickupToken(null);
            r.setPickupTokenHash(null);
            r.setPickupCode(null);
            r.setPickupCodeHash(null);
            redemptions.save(r);
        }
        redemptions.flush();
    }

    /**
     * Leaves the crews first (ownership passes on, an empty crew is deleted), then workouts with their photos
     * (files too), reactions and reports, then the profiles with everything hanging on them, and the household.
     */
    private void deleteFamilyData(String familyId) {
        List<AppProfile> all = profiles.findByFamilyIdOrderByCreatedAtAscIdAsc(familyId);
        for (AppProfile p : all) {
            crews.removeProfile(p.getId());
        }
        reports.deleteFiledByFamily(familyId);
        List<String> workoutIds = workouts.findByFamilyId(familyId).stream().map(Workout::getId).toList();
        List<WorkoutPhoto> files = workoutIds.isEmpty() ? List.of() : photos.findByWorkoutIdIn(workoutIds);
        workouts.deleteAllByFamilyId(familyId); // participants, photos, reactions, reports cascade
        workouts.flush();
        files.forEach(workoutService::deleteFile);
        anonymiseRedemptions(familyId);
        profiles.deleteAll(all);
        profiles.flush();
        activity.deleteAllByFamilyId(familyId);
        families.deleteById(familyId);
        families.flush();
    }
}
