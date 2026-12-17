package cz.hopik4kids.cms.familyapp.workouts;

import cz.hopik4kids.cms.familyapp.workouts.Polyline.Point;

import java.util.ArrayList;
import java.util.List;

/**
 * What others see of a route (docs/app-v2.md §3.4): the first and last {@link #TRIM_M} meters are cut off,
 * so nobody learns where the household lives; a route shorter than {@link #MIN_LENGTH_M} isn't shown at all.
 * The cut points are interpolated on the segment, so the trimmed route starts exactly 300 m in.
 */
public final class RoutePrivacy {

    public static final double TRIM_M = 300;
    public static final double MIN_LENGTH_M = 1_000;

    private RoutePrivacy() {
    }

    /** The route for others, or null (too short, or not a valid polyline). */
    public static String trimmed(String encoded) {
        if (encoded == null || encoded.isEmpty()) {
            return null;
        }
        List<Point> points;
        try {
            points = Polyline.decode(encoded);
        } catch (IllegalArgumentException e) {
            return null;
        }
        double total = Polyline.length(points);
        if (points.size() < 2 || total < MIN_LENGTH_M) {
            return null;
        }
        return Polyline.encode(cut(points, TRIM_M, total - TRIM_M));
    }

    /** The part of the line between {@code from} and {@code to} meters along it. */
    static List<Point> cut(List<Point> points, double from, double to) {
        List<Point> out = new ArrayList<>();
        double walked = 0;
        for (int i = 1; i < points.size(); i++) {
            Point a = points.get(i - 1);
            Point b = points.get(i);
            double seg = Polyline.distance(a, b);
            double start = walked;
            double end = walked + seg;
            if (end >= from && start <= to && seg > 0) {
                if (out.isEmpty()) {
                    out.add(start >= from ? a : interpolate(a, b, (from - start) / seg));
                }
                out.add(end <= to ? b : interpolate(a, b, (to - start) / seg));
            }
            walked = end;
            if (walked > to) {
                break;
            }
        }
        return out;
    }

    private static Point interpolate(Point a, Point b, double t) {
        return new Point(a.lat() + (b.lat() - a.lat()) * t, a.lng() + (b.lng() - a.lng()) * t);
    }
}
