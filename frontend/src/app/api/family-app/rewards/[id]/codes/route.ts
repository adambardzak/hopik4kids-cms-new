import { NextRequest, NextResponse } from "next/server";
import { revalidatePath } from "next/cache";
import { BACKEND_URL } from "@/lib/api";
import { getToken } from "@/lib/session";

/**
 * Proxies the discount-code CSV import (multipart field `file`) with the cookie JWT.
 * A route handler rather than a server action: CSVs can exceed the 1 MB action body limit.
 */
export async function POST(request: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const token = await getToken();
  if (!token) return NextResponse.json({ error: "Přihlas se znovu" }, { status: 401 });

  const { id } = await params;
  const formData = await request.formData();
  const res = await fetch(`${BACKEND_URL}/admin/api/family-app/rewards/${encodeURIComponent(id)}/codes`, {
    method: "POST",
    headers: { Authorization: `Bearer ${token}` },
    body: formData,
    cache: "no-store",
  });

  const data = await res.json().catch(() => null);
  if (!res.ok) {
    return NextResponse.json({ error: data?.error?.message ?? "Nahrání kódů selhalo" }, { status: res.status });
  }
  revalidatePath("/admin/aplikace/odmeny");
  return NextResponse.json(data);
}
