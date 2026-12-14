package cz.hopik4kids.cms.familyapp.web;

import cz.hopik4kids.cms.familyapp.service.LeaderboardService;
import cz.hopik4kids.cms.familyapp.web.dto.LeaderboardEntryDto;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

/** {@code GET /app/api/leaderboard?scope=class|kindergarten} (docs/family-app.md §4.9). */
@RestController
public class FamilyLeaderboardController {

    private final LeaderboardService leaderboard;

    public FamilyLeaderboardController(LeaderboardService leaderboard) {
        this.leaderboard = leaderboard;
    }

    @GetMapping("/app/api/leaderboard")
    public List<LeaderboardEntryDto> leaderboard(@RequestParam(defaultValue = "class") String scope) {
        return leaderboard.leaderboard(scope, Instant.now());
    }
}
