package cz.hopik4kids.cms.familyapp.web;

import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.familyapp.service.LeaderboardService;
import cz.hopik4kids.cms.familyapp.web.dto.LeaderboardDto;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

/** {@code GET /app/api/leaderboard?scope=school} or {@code ?scope=crew&crewId=} (docs/family-app.md §4.9). */
@RestController
public class FamilyLeaderboardController {

    private final LeaderboardService leaderboard;

    public FamilyLeaderboardController(LeaderboardService leaderboard) {
        this.leaderboard = leaderboard;
    }

    @GetMapping("/app/api/leaderboard")
    public LeaderboardDto leaderboard(@AuthenticationPrincipal FamilyPrincipal p,
                                      @RequestParam(defaultValue = "school") String scope,
                                      @RequestParam(required = false) String crewId) {
        return leaderboard.leaderboard(p.familyId(), scope, crewId, Instant.now());
    }
}
