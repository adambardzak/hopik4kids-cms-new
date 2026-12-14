package cz.hopik4kids.cms.familyapp.web.dto;

import cz.hopik4kids.cms.familyapp.domain.AppFamily;

import java.util.List;

/** Mobile {@code Family}. */
public record FamilyDto(String id, List<String> parentIds, List<String> childIds,
                        boolean leaderboardOptIn, String publicNickname) {

    public static FamilyDto from(AppFamily f, List<String> parentIds, List<String> childIds) {
        return new FamilyDto(f.getId(), parentIds, childIds, f.isLeaderboardOptIn(), f.getPublicNickname());
    }
}
