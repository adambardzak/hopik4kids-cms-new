package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.repository.SchoolRepository;
import cz.hopik4kids.cms.familyapp.schools.SchoolText;
import cz.hopik4kids.cms.familyapp.web.dto.CityDto;
import cz.hopik4kids.cms.familyapp.web.dto.SchoolDto;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Cities and schools the app offers when adding a child (docs/family-app.md §5): city → school. Cities
 * (~6 000) are held in memory and rebuilt after every import; schools of one city come from the database.
 */
@Service
public class SchoolDirectoryService {

    static final int MAX_CITIES = 20;

    private static final Collator CS = Collator.getInstance(Locale.forLanguageTag("cs-CZ"));

    private final NamedParameterJdbcTemplate jdbc;
    private final SchoolRepository schools;
    private volatile List<City> cities;

    public SchoolDirectoryService(NamedParameterJdbcTemplate jdbc, SchoolRepository schools) {
        this.jdbc = jdbc;
        this.schools = schools;
    }

    private record City(String id, String name, String district, int schoolCount, String folded, List<String> words) {
    }

    /**
     * Up to 20 cities. Every word of {@code q} must be the start of some word of the city name, ignoring case
     * and diacritics ("plz" → Plzeň, "hradec" and "kral" → Hradec Králové). Names starting with the query
     * first, then by number of schools. Empty {@code q} = the 20 cities with most schools.
     */
    public List<CityDto> cities(String q) {
        List<String> tokens = Arrays.stream(SchoolText.fold(q == null ? "" : q).split("[^a-z0-9]+"))
                .filter(t -> !t.isEmpty()).toList();
        String prefix = String.join(" ", tokens);
        Comparator<City> bySize = Comparator.comparingInt(City::schoolCount).reversed()
                .thenComparing(City::name, CS);
        Comparator<City> order = tokens.isEmpty() ? bySize
                : Comparator.comparing((City c) -> !c.folded().startsWith(prefix)).thenComparing(bySize);
        return cities().stream()
                .filter(c -> tokens.stream().allMatch(t -> c.words().stream().anyMatch(w -> w.startsWith(t))))
                .sorted(order)
                .limit(MAX_CITIES)
                .map(c -> new CityDto(c.id(), c.name(), c.district(), c.schoolCount()))
                .toList();
    }

    /** Active schools of a city, kindergartens and primary schools together, by name (Czech collation). */
    @Transactional(readOnly = true)
    public List<SchoolDto> schools(String cityId) {
        if (cityId == null || cityId.isBlank()) {
            return List.of();
        }
        return schools.findByCityKeyAndActiveTrue(cityId.trim()).stream()
                .map(SchoolDto::from)
                .sorted(Comparator.comparing(SchoolDto::name, CS)
                        .thenComparing(s -> s.street() == null ? "" : s.street(), CS)
                        .thenComparing(SchoolDto::kind))
                .toList();
    }

    /** Called after an import changed the table. */
    public void invalidate() {
        cities = null;
    }

    private List<City> cities() {
        List<City> c = cities;
        if (c == null) {
            c = load();
            cities = c;
        }
        return c;
    }

    /** One city per key; if spellings differ within a key ("Frýdek-Místek" / "Frýdek - Místek"), the most common wins. */
    private List<City> load() {
        Map<String, Map<String, Integer>> names = new HashMap<>();
        Map<String, String> districts = new HashMap<>();
        Map<String, Integer> counts = new HashMap<>();
        jdbc.query("""
                select city_key, city, district, count(*) as n from school
                 where active = true group by city_key, city, district
                """, new MapSqlParameterSource(), rs -> {
            String key = rs.getString("city_key");
            int n = rs.getInt("n");
            names.computeIfAbsent(key, k -> new HashMap<>()).merge(rs.getString("city"), n, Integer::sum);
            districts.putIfAbsent(key, rs.getString("district"));
            counts.merge(key, n, Integer::sum);
        });
        List<City> out = new ArrayList<>(counts.size());
        for (var e : counts.entrySet()) {
            String name = names.get(e.getKey()).entrySet().stream()
                    .max(Map.Entry.<String, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey()))
                    .orElseThrow().getKey();
            String folded = SchoolText.fold(name);
            out.add(new City(e.getKey(), name, districts.get(e.getKey()), e.getValue(), folded,
                    Arrays.stream(folded.split("[^a-z0-9]+")).filter(w -> !w.isEmpty()).toList()));
        }
        return List.copyOf(out);
    }
}
