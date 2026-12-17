import { NextRequest, NextResponse } from "next/server";
import { revalidatePath } from "next/cache";
import { BACKEND_URL } from "@/lib/api";
import { getToken } from "@/lib/session";

/**
 * Proxies the school register CSV upload (multipart `file` + `kind`) with the cookie JWT.
 * A route handler rather than a server action: the export is ~11 MB, far over the 1 MB action limit.
 */
export async function POST(request: NextRequest) {
  const token = await getToken();
  if (!token) return NextResponse.json({ error: "Přihlas se znovu" }, { status: 401 });

  const formData = await request.formData();
  const res = await fetch(`${BACKEND_URL}/admin/api/family-app/schools/import/upload`, {
    method: "POST",
    headers: { Authorization: `Bearer ${token}` },
    body: formData,
    cache: "no-store",
  });

  const data = await res.json().catch(() => null);
  if (!res.ok) {
    return NextResponse.json({ error: data?.error?.message ?? "Import selhal" }, { status: res.status });
  }
  revalidatePath("/admin/aplikace/skoly");
  return NextResponse.json(data);
}
