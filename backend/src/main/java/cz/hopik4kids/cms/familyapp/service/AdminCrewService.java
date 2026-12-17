package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.AppCrew;
import cz.hopik4kids.cms.familyapp.repository.AppCrewMemberRepository;
import cz.hopik4kids.cms.familyapp.repository.AppCrewRepository;
import cz.hopik4kids.cms.familyapp.repository.AppProfileRepository;
import cz.hopik4kids.cms.familyapp.domain.AppProfile;
import cz.hopik4kids.cms.familyapp.web.dto.CrewDtos.AdminCrewDetail;
import cz.hopik4kids.cms.familyapp.web.dto.CrewDtos.AdminCrewMember;
import cz.hopik4kids.cms.familyapp.web.dto.CrewDtos.AdminCrewRow;
import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.usersrbac.service.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/** Admin "Party" (docs/family-app.md §6): list, detail, delete a crew, remove a member. */
@Service
public class AdminCrewService {

    private final AppCrewRepository crews;
    private final AppCrewMemberRepository members;
    private final CrewService crewService;
    private final AuditService audit;
    private final AppProfileRepository profiles;

    public AdminCrewService(AppCrewRepository crews, AppCrewMemberRepository members, CrewService crewService,
                            AuditService audit, AppProfileRepository profiles) {
        this.profiles = profiles;
        this.crews = crews;
        this.members = members;
        this.crewService = crewService;
        this.audit = audit;
    }

    /** Newest first. Crews are few (small groups of families), so no paging. */
    @Transactional(readOnly = true)
    public List<AdminCrewRow> list() {
        return crews.findAllByOrderByCreatedAtDesc().stream()
                .map(c -> new AdminCrewRow(c.getId(), c.getName(), c.getInviteCode(),
                        (int) members.countByCrewId(c.getId()), c.getOwnerProfileId(),
                        profiles.findById(c.getOwnerProfileId()).map(AppProfile::getFamilyId).orElse(null),
                        c.getCreatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public AdminCrewDetail detail(String id) {
        AppCrew c = crews.findById(id).orElseThrow(AdminCrewService::notFound);
        List<AdminCrewMember> list = crewService.memberInfos(c, Instant.now()).stream()
                .map(m -> new AdminCrewMember(m.profileId(), m.familyId(), m.nickname(), m.avatar(), m.kind(), m.owner(),
                        m.joinedAt(), m.points(), m.xpThisMonth()))
                .toList();
        return new AdminCrewDetail(c.getId(), c.getName(), c.getInviteCode(), c.getCreatedAt(), CrewService.MAX_MEMBERS,
                list);
    }

    @Transactional
    public void delete(String id) {
        AppCrew c = crews.lockById(id).orElseThrow(AdminCrewService::notFound);
        crews.delete(c); // members go with it (ON DELETE CASCADE)
        audit.record("familyapp.crew.delete", "AppCrew", id);
    }

    /** Same rules as leaving: ownership passes on, the last member out deletes the crew. */
    @Transactional
    public void removeMember(String crewId, String profileId) {
        crews.findById(crewId).orElseThrow(AdminCrewService::notFound);
        if (!crewService.removeFromCrew(crewId, profileId)) {
            throw ApiException.notFound("Profil v partě není");
        }
        audit.record("familyapp.crew.remove_member", "AppCrew", crewId, "{\"profileId\":\"" + profileId + "\"}");
    }

    private static ApiException notFound() {
        return ApiException.notFound("Parta nenalezena");
    }
}
