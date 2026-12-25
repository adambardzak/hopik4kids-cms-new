package cz.hopik4kids.cms.familyapp.web.dto;

import cz.hopik4kids.cms.familyapp.web.dto.HouseholdDtos.Member;
import cz.hopik4kids.cms.familyapp.web.dto.ProfileDtos.Profile;

import java.util.List;

/**
 * Mobile {@code Me}. {@code profiles} (docs/app-v2.md §4) are everyone in the household who moves;
 * {@code children} (v1) are the child profiles in the v1 shape, kept until the app moves to profiles.
 * {@code members}: the signed-in adults of the household, oldest first (§3.9).
 */
public record MeDto(ParentDto parent, FamilyDto family, List<ChildDto> children, List<Profile> profiles,
                    List<Member> members) {
}
