package cz.hopik4kids.cms.familyapp.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import cz.hopik4kids.cms.familyapp.domain.Challenge;

import java.util.Locale;

/**
 * Mobile {@code ChallengeGoal} union: {@code {kind:'total',target}}, {@code {kind:'daily',dailyTarget,requiredDays}}
 * or {@code {kind:'manual'}}. Fields that don't belong to the kind are omitted.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record GoalDto(String kind, Integer target, Integer dailyTarget, Integer requiredDays) {

    public static GoalDto from(Challenge c) {
        String kind = c.getGoalKind().name().toLowerCase(Locale.ROOT);
        return switch (c.getGoalKind()) {
            case TOTAL -> new GoalDto(kind, c.getTarget(), null, null);
            case DAILY -> new GoalDto(kind, null, c.getDailyTarget(), c.getRequiredDays());
            case MANUAL -> new GoalDto(kind, null, null, null);
        };
    }
}
