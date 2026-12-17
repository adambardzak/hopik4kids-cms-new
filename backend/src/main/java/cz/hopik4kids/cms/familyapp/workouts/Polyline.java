package cz.hopik4kids.cms.familyapp.workouts;

import java.util.ArrayList;
import java.util.List;

/**
 * Google encoded polyline algorithm, precision 5 (what {@code react-native-maps} and the Google tools use).
 * https://developers.google.com/maps/documentation/utilities/polylinealgorithm
 */
public final class Polyline {

    private static final double FACTOR = 1e5;
    private static final double EARTH_RADIUS_M = 6_371_008.8;

    private Polyline() {
    }

    public record Point(double lat, double lng) {
    }

    /** Throws {@link IllegalArgumentException} for anything that isn't a valid polyline of real coordinates. */
    public static List<Point> decode(String encoded) {
        List<Point> out = new ArrayList<>();
        int index = 0;
        int lat = 0;
        int lng = 0;
        int len = encoded.length();
        while (index < len) {
            int[] r = next(encoded, index);
            lat += r[0];
            r = next(encoded, r[1]);
            lng += r[0];
            index = r[1];
            double la = lat / FACTOR;
            double lo = lng / FACTOR;
            if (Math.abs(la) > 90 || Math.abs(lo) > 180) {
                throw new IllegalArgumentException("Coordinate out of range");
            }
            out.add(new Point(la, lo));
        }
        return out;
    }

    /** Returns {value, next index}. */
    private static int[] next(String s, int index) {
        int result = 0;
        int shift = 0;
        int b;
        do {
            if (index >= s.length()) {
                throw new IllegalArgumentException("Truncated polyline");
            }
            b = s.charAt(index++) - 63;
            if (b < 0 || b > 63 || shift > 30) {
                throw new IllegalArgumentException("Invalid polyline character");
            }
            result |= (b & 0x1f) << shift;
            shift += 5;
        } while (b >= 0x20);
        return new int[] {(result & 1) != 0 ? ~(result >> 1) : (result >> 1), index};
    }

    public static String encode(List<Point> points) {
        StringBuilder sb = new StringBuilder();
        long prevLat = 0;
        long prevLng = 0;
        for (Point p : points) {
            long lat = Math.round(p.lat() * FACTOR);
            long lng = Math.round(p.lng() * FACTOR);
            write(sb, lat - prevLat);
            write(sb, lng - prevLng);
            prevLat = lat;
            prevLng = lng;
        }
        return sb.toString();
    }

    private static void write(StringBuilder sb, long value) {
        long v = value < 0 ? ~(value << 1) : (value << 1);
        while (v >= 0x20) {
            sb.append((char) ((0x20 | (v & 0x1f)) + 63));
            v >>= 5;
        }
        sb.append((char) (v + 63));
    }

    /** Great-circle distance (haversine) in meters. */
    public static double distance(Point a, Point b) {
        double dLat = Math.toRadians(b.lat() - a.lat());
        double dLng = Math.toRadians(b.lng() - a.lng());
        double h = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(a.lat())) * Math.cos(Math.toRadians(b.lat())) * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 2 * EARTH_RADIUS_M * Math.asin(Math.min(1, Math.sqrt(h)));
    }

    public static double length(List<Point> points) {
        double sum = 0;
        for (int i = 1; i < points.size(); i++) {
            sum += distance(points.get(i - 1), points.get(i));
        }
        return sum;
    }
}
