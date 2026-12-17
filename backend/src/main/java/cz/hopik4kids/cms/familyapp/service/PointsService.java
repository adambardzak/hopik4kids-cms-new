package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.Challenge;
import cz.hopik4kids.cms.familyapp.domain.PointsLedgerEntry;
import cz.hopik4kids.cms.familyapp.domain.PointsReason;
import cz.hopik4kids.cms.familyapp.repository.PointsLedgerRepository;
import cz.hopik4kids.cms.familyapp.web.dto.LedgerEntryDto;
import cz.hopik4kids.cms.familyapp.web.dto.PointsSummaryDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Points ledger per profile (docs/family-app.md §2, §4.1, docs/app-v2.md §1): balance is the sum of deltas, never stored. */
@Service
public class PointsService {

    /** What counts as "earned" for Hopík's growth: spending and refunds don't move it. */
    private static final List<PointsReason> EARNED = List.of(PointsReason.CHALLENGE_COMPLETED, PointsReason.ADMIN_ADJUSTMENT);

    private final PointsLedgerRepository ledger;
    private final int dailyCap;

    public PointsService(PointsLedgerRepository ledger, @Value("${app.family.daily-points-cap:100}") int dailyCap) {
        this.ledger = ledger;
        this.dailyCap = dailyCap;
    }

    @Transactional(readOnly = true)
    public PointsSummaryDto summary(String profileId) {
        Instant now = Instant.now();
        return new PointsSummaryDto(
                ledger.balance(profileId),
                Math.max(0, ledger.sumByReasons(profileId, EARNED)),
                earnedOn(profileId, FamilyTime.today(now)),
                dailyCap);
    }

    @Transactional(readOnly = true)
    public List<LedgerEntryDto> ledger(String profileId, String familyId) {
        return ledger.findByProfileIdOrderByCreatedAtDesc(profileId).stream()
                .map(e -> LedgerEntryDto.from(e, familyId)).toList();
    }

    /**
     * Pays out a completed challenge, capped so the profile's challenge points for the Prague day stay
     * within the daily cap; the rest is forfeited (the row is written anyway, possibly with 0, so the
     * completion is on record and the unique index guarantees a single payout). Caller holds the household lock.
     */
    @Transactional
    public PointsLedgerEntry awardChallenge(String profileId, Challenge c, Instant now) {
        if (ledger.existsByChallengeIdAndProfileIdAndReason(c.getId(), profileId, PointsReason.CHALLENGE_COMPLETED)) {
            return null;
        }
        long earnedToday = earnedOn(profileId, FamilyTime.today(now));
        int delta = (int) Math.max(0, Math.min(c.getPoints(), dailyCap - earnedToday));
        PointsLedgerEntry e = new PointsLedgerEntry();
        e.setProfileId(profileId);
        e.setDelta(delta);
        e.setReason(PointsReason.CHALLENGE_COMPLETED);
        e.setChallengeId(c.getId());
        if (delta < c.getPoints()) {
            e.setNote("Denní limit bodů: připsáno " + delta + " z " + c.getPoints());
        }
        return ledger.saveAndFlush(e);
    }

    @Transactional
    public PointsLedgerEntry adjust(String profileId, int delta, String note, String adminUserId) {
        PointsLedgerEntry e = new PointsLedgerEntry();
        e.setProfileId(profileId);
        e.setDelta(delta);
        e.setReason(PointsReason.ADMIN_ADJUSTMENT);
        e.setNote(note);
        e.setCreatedBy(adminUserId);
        return ledger.save(e);
    }

    public long balance(String profileId) {
        return ledger.balance(profileId);
    }

    public int dailyCap() {
        return dailyCap;
    }

    private long earnedOn(String profileId, LocalDate day) {
        return ledger.sumBetween(profileId, PointsReason.CHALLENGE_COMPLETED,
                FamilyTime.startOf(day), FamilyTime.startOf(day.plusDays(1)));
    }
}
