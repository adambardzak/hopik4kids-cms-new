import { decodePolyline } from "@/lib/family-app";

/**
 * A route drawn as an SVG polyline, no map tiles (admin only). Equirectangular projection scaled by
 * cos(latitude), which is plenty for a few kilometres; start green, finish red.
 */
export function RouteSvg({ encoded, className }: { encoded: string; className?: string }) {
  const points = decodePolyline(encoded);
  if (points.length < 2) {
    return <p className="text-sm text-[var(--muted-foreground)]">Trasu nejde nakreslit.</p>;
  }
  const midLat = points.reduce((s, [lat]) => s + lat, 0) / points.length;
  const k = Math.cos((midLat * Math.PI) / 180);
  const xy = points.map(([lat, lng]) => [lng * k, -lat] as const);
  const xs = xy.map((p) => p[0]);
  const ys = xy.map((p) => p[1]);
  const minX = Math.min(...xs);
  const minY = Math.min(...ys);
  const w = Math.max(...xs) - minX || 1e-6;
  const h = Math.max(...ys) - minY || 1e-6;
  const size = 600;
  const pad = 16;
  const scale = (size - 2 * pad) / Math.max(w, h);
  const vw = w * scale + 2 * pad;
  const vh = h * scale + 2 * pad;
  const pts = xy.map(([x, y]) => [(x - minX) * scale + pad, (y - minY) * scale + pad] as const);
  const [sx, sy] = pts[0];
  const [ex, ey] = pts[pts.length - 1];

  return (
    <svg
      viewBox={`0 0 ${vw.toFixed(1)} ${vh.toFixed(1)}`}
      className={className}
      role="img"
      aria-label="Trasa tréninku"
    >
      <rect width={vw} height={vh} rx={8} fill="var(--muted)" />
      <polyline
        points={pts.map(([x, y]) => `${x.toFixed(1)},${y.toFixed(1)}`).join(" ")}
        fill="none"
        stroke="var(--primary)"
        strokeWidth={3}
        strokeLinejoin="round"
        strokeLinecap="round"
      />
      <circle cx={sx} cy={sy} r={6} fill="#16a34a" stroke="white" strokeWidth={2} />
      <circle cx={ex} cy={ey} r={6} fill="#dc2626" stroke="white" strokeWidth={2} />
    </svg>
  );
}
