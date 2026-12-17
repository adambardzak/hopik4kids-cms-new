package cz.hopik4kids.cms.familyapp.workouts;

import cz.hopik4kids.cms.familyapp.workouts.Polyline.Point;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/** Encoded polyline (Google, precision 5) and the 300 m trim of routes shown to others (docs/app-v2.md §3.4). */
class PolylineTest {

    @Test
    void encodesAndDecodesGooglesExample() {
        List<Point> points = List.of(new Point(38.5, -120.2), new Point(40.7, -120.95), new Point(43.252, -126.453));
        assertThat(Polyline.encode(points)).isEqualTo("_p~iF~ps|U_ulLnnqC_mqNvxq`@");
        List<Point> back = Polyline.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@");
        assertThat(back).hasSize(3);
        assertThat(back.get(2).lat()).isCloseTo(43.252, within(1e-9));
        assertThat(back.get(2).lng()).isCloseTo(-126.453, within(1e-9));
        assertThat(Polyline.decode("")).isEmpty();
        assertThatThrownBy(() -> Polyline.decode("_p~iF~ps|U_")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Polyline.decode("  ")).isInstanceOf(IllegalArgumentException.class);
    }

    private static List<Point> east(int n, double step) {
        List<Point> pts = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            pts.add(new Point(50.0, 14.0 + i * step));
        }
        return pts;
    }

    @Test
    void trimsThreeHundredMetersAtBothEndsAndHidesShortRoutes() {
        List<Point> route = east(41, 0.001); // ~71.5 m apart at 50° N, ~2.86 km
        double total = Polyline.length(route);
        List<Point> trimmed = Polyline.decode(RoutePrivacy.trimmed(Polyline.encode(route)));
        assertThat(Polyline.length(trimmed)).isCloseTo(total - 600, within(2.0));
        assertThat(Polyline.distance(route.get(0), trimmed.get(0))).isCloseTo(300, within(1.5));
        assertThat(Polyline.distance(route.get(40), trimmed.get(trimmed.size() - 1))).isCloseTo(300, within(1.5));

        assertThat(RoutePrivacy.trimmed(Polyline.encode(east(13, 0.001)))).isNull(); // ~860 m < 1 km
        assertThat(RoutePrivacy.trimmed(null)).isNull();
        assertThat(RoutePrivacy.trimmed("!!!")).isNull();
    }
}
