"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { LogOut, ChevronDown, LayoutDashboard, Users2, CalendarDays, CalendarClock, ClipboardCheck, FileText, TrendingUp, BookOpen, CalendarPlus, MapPin, Newspaper, ClipboardList, Menu, X, Hourglass, Clock, Receipt, ArrowLeftRight, CalendarRange, FileEdit, Settings, Mail, Camera, Smartphone, Trophy, House, Gift, Handshake, QrCode, School, UsersRound, Activity, Flag, Shirt, NotebookPen, Clapperboard, type LucideIcon } from "lucide-react";
import type { IconKey, NavModule } from "@/lib/nav";
import { activeItemHref, moduleForPath } from "@/lib/nav";
import type { Session } from "@/lib/types";
import { cn } from "@/lib/utils";
import { Button } from "@/components/ui/button";
import { Tooltip } from "@/components/ui/tooltip";
import { NotificationToggle } from "@/components/notification-toggle";
import { ThemeToggle } from "@/components/theme-toggle";

const ICONS: Record<IconKey, LucideIcon> = {
  dashboard: LayoutDashboard,
  registrations: ClipboardList,
  programs: CalendarDays,
  locations: MapPin,
  articles: Newspaper,
  team: Users2,
  schedule: CalendarClock,
  attendance: ClipboardCheck,
  billing: FileText,
  marketing: TrendingUp,
  documents: BookOpen,
  shifts: CalendarPlus,
  waitlist: Hourglass,
  worklog: Clock,
  records: Receipt,
  mail: Mail,
  matching: ArrowLeftRight,
  operations: CalendarRange,
  participants: Users2,
  content: FileEdit,
  settings: Settings,
  consents: Camera,
  app: Smartphone,
  challenges: Trophy,
  families: House,
  rewards: Gift,
  sponsors: Handshake,
  pickup: QrCode,
  schools: School,
  crews: UsersRound,
  workouts: Activity,
  reports: Flag,
  wardrobe: Shirt,
  lessonlog: NotebookPen,
  prplan: Clapperboard,
};

const ROLE_LABELS: Record<string, string> = {
  owner: "Vlastník",
  admin: "Správce",
  trainer: "Trenér",
  accountant: "Účetní",
  pr: "PR manažer",
  viewer: "Náhled",
};

export function Sidebar({ modules, session }: { modules: NavModule[]; session: Session }) {
  const pathname = usePathname();
  const router = useRouter();
  const [open, setOpen] = useState(false);

  const activeModule = moduleForPath(pathname, session.role);
  // Only the module you are in is expanded; the others stay one line each.
  const activeId = activeModule?.id;
  const [expanded, setExpanded] = useState<Set<string>>(() => new Set(["provoz", ...(activeId ? [activeId] : [])]));
  // Opens a group when you navigate into it. Keyed on the id (not the module object, which is a new
  // object every render), otherwise the group you are in could never be collapsed by hand.
  useEffect(() => {
    if (activeId) setExpanded((prev) => (prev.has(activeId) ? prev : new Set(prev).add(activeId)));
  }, [activeId]);
  const toggleModule = (id: string) =>
    setExpanded((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });

  // Close the mobile drawer whenever the route changes.
  useEffect(() => {
    setOpen(false);
  }, [pathname]);

  // Lock body scroll while the drawer is open.
  useEffect(() => {
    document.body.style.overflow = open ? "hidden" : "";
    return () => {
      document.body.style.overflow = "";
    };
  }, [open]);

  async function logout() {
    await fetch("/api/auth/logout", { method: "POST" });
    router.replace("/login");
    router.refresh();
  }

  // One grouped list for desktop and the mobile drawer: every page is one click away.
  const navList = (
    <nav className="flex min-h-0 flex-1 flex-col gap-2 overflow-y-auto overflow-x-hidden px-3 py-2">
      {modules.map((m) => {
        const open = !m.title || expanded.has(m.id);
        return (
          <div key={m.id} className="flex flex-col gap-0.5">
            {m.title && (
              <button
                type="button"
                onClick={() => toggleModule(m.id)}
                aria-expanded={open}
                className="flex items-center justify-between rounded-[var(--radius-control)] px-3 py-1.5 text-xs font-semibold text-[var(--muted-foreground)] hover:text-[var(--foreground)]"
              >
                {m.title}
                <ChevronDown className={cn("h-3.5 w-3.5 transition-transform", !open && "-rotate-90")} />
              </button>
            )}
            {open &&
              m.items.map((item) => {
                const active = item.href === activeItemHref(m.items, pathname);
                const Icon = ICONS[item.icon];
                return (
                  <Link
                    key={item.href}
                    href={item.href}
                    aria-current={active ? "page" : undefined}
                    className={cn(
                      "flex items-center gap-3 rounded-[var(--radius-control)] px-3 py-2 text-sm transition-colors",
                      active
                        ? "bg-[var(--muted)] font-semibold text-[var(--foreground)]"
                        : "font-medium text-[var(--muted-foreground)] hover:bg-[var(--muted)]/70 hover:text-[var(--foreground)]",
                    )}
                  >
                    <Icon className={cn("h-[18px] w-[18px] shrink-0", active && "text-[var(--primary)]")} strokeWidth={1.9} />
                    {item.label}
                  </Link>
                );
              })}
          </div>
        );
      })}
    </nav>
  );

  const initials = (session.name ?? session.email)
    .split(/[\s@.]+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((w) => w[0]!.toUpperCase())
    .join("");

  const account = (
    <div className="border-t border-[var(--border)] p-3">
      <div className="flex items-center gap-3 rounded-[var(--radius-control)] px-2 py-1.5">
        <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-[var(--primary-soft)] text-sm font-bold text-[var(--primary)]">
          {initials}
        </span>
        <div className="min-w-0 flex-1">
          <p className="truncate text-sm font-semibold">{session.name ?? session.email}</p>
          <p className="text-xs text-[var(--muted-foreground)]">{ROLE_LABELS[session.role] ?? session.role}</p>
        </div>
        <ThemeToggle iconOnly />
        <Tooltip label="Odhlásit se" side="top">
          <button
            onClick={logout}
            aria-label="Odhlásit se"
            className="rounded-md p-2 text-[var(--muted-foreground)] hover:bg-[var(--muted)] hover:text-[var(--foreground)]"
          >
            <LogOut className="h-[18px] w-[18px]" />
          </button>
        </Tooltip>
      </div>
      {(session.role === "owner" || session.role === "admin") && (
        <div className="mt-1 px-2">
          <NotificationToggle quiet />
        </div>
      )}
    </div>
  );

  const brand = (
    <div className="flex items-center gap-2.5 px-5 py-5">
      {/* eslint-disable-next-line @next/next/no-img-element */}
      <img src="/logo.svg" alt="" className="h-8 w-auto shrink-0" />
      <span className="font-display text-lg font-bold">Hopík4Kids</span>
    </div>
  );

  return (
    <>
      {/* Mobile top bar with hamburger (hidden on md+). Respects the notch / dynamic island. */}
      <div
        className="sticky top-0 z-30 flex items-center gap-2 border-b border-[var(--border)] bg-[var(--background)] p-3 md:hidden"
        style={{
          paddingTop: "max(0.75rem, env(safe-area-inset-top))",
          paddingLeft: "max(0.75rem, env(safe-area-inset-left))",
          paddingRight: "max(0.75rem, env(safe-area-inset-right))",
        }}
      >
        <button
          onClick={() => setOpen(true)}
          className="rounded-md p-2 hover:bg-[var(--muted)]"
          aria-label="Otevřít menu"
        >
          <Menu className="h-5 w-5" />
        </button>
        {/* eslint-disable-next-line @next/next/no-img-element */}
        <img src="/logo.svg" alt="" className="h-7 w-auto" />
        <span className="font-display font-bold">Hopík4Kids</span>
      </div>

      {/* Desktop sidebar: all pages, grouped by module. */}
      <aside className="hidden h-full w-64 shrink-0 flex-col overflow-hidden border-r border-[var(--border)] bg-[var(--background)] md:flex">
        {brand}
        {navList}
        {account}
      </aside>

      {/* Mobile drawer + overlay */}
      {open && (
        <div className="fixed inset-0 z-50 md:hidden">
          <div
            className="absolute inset-0 bg-black/40"
            onClick={() => setOpen(false)}
            aria-hidden
          />
          <aside
            className="h4k-drawer absolute left-0 top-0 flex h-full w-72 max-w-[85vw] flex-col border-r border-[var(--border)] bg-[var(--background)] shadow-xl"
            style={{
              paddingTop: "env(safe-area-inset-top)",
              paddingBottom: "env(safe-area-inset-bottom)",
              paddingLeft: "env(safe-area-inset-left)",
            }}
          >
            <div className="flex items-center justify-between pr-2">
              {brand}
              <button
                onClick={() => setOpen(false)}
                className="rounded-md p-2 hover:bg-[var(--muted)]"
                aria-label="Zavřít menu"
              >
                <X className="h-5 w-5" />
              </button>
            </div>
            {navList}
            {account}
          </aside>
        </div>
      )}
    </>
  );
}
