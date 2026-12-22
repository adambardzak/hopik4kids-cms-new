package cz.hopik4kids.cms.scheduling.web.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * A lesson occurrence offered to trainers for shift-signup (prd §7.4).
 * Carries occupancy (how many trainers needed vs. signed up) and the current user's own status.
 */
public record ShiftSlotDto(
        String programId,
        String programName,
        String type,
        LocalDate date,
        String startTime,
        String endTime,
        String locationName,
        int trainersNeeded,
        int approvedCount,
        int pendingCount,
        String mySignupId,
        String myStatus,
        List<ShiftSignupTrainerDto> signups,
        List<ShiftNoteDto> notes
) {
    /** A message from PR to the trainers of this lesson ("film the kids running towards the camera"). */
    public record ShiftNoteDto(String id, String text, String authorName, java.time.Instant createdAt, boolean mine) {}

    /** {@code kind} = TRAINER (regular shift) or FILMING (PR manager comes to film). */
    public record ShiftSignupTrainerDto(String signupId, String trainerId, String trainerName, String status,
                                        String kind) {}
}
