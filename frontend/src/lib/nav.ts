import type { Role } from "./types";

/** Icon keys resolved to Lucide components in the (client) Sidebar - keeps nav data serializable. */
export type IconKey =
  | "dashboard" | "registrations" | "programs" | "locations" | "articles" | "team"
  | "schedule" | "attendance" | "billing" | "marketing" | "documents" | "shifts"
  | "waitlist" | "mail" | "worklog" | "records" | "matching"
  | "operations" | "participants" | "content" | "settings" | "consents" | "app"
  | "challenges" | "families" | "rewards" | "sponsors" | "pickup" | "schools" | "crews"
  | "workouts" | "reports" | "wardrobe" | "lessonlog" | "prplan";

export interface NavItem {
  href: string;
  label: string;
  icon: IconKey;
  roles: Role[]; // roles allowed to see this item (module composition per prd §6, §12A.4)
}

export interface NavModule {
  /** Stable id for the module. */
  id: string;
  /** Sidebar label; null = a standalone top-level link (e.g. the dashboard). */
  title: string | null;
  /** Module-level icon shown in the sidebar. */
  icon: IconKey;
  /** Pages belonging to the module (rendered as tabs at the top of the page). */
  items: NavItem[];
}

/**
 * Admin navigation as modules (prd §6, §12A.4). The sidebar shows the dashboard + one entry per
 * module; the module's pages appear as tabs at the top of the page. Backend still enforces RBAC
 * on every API call (prd §7.5) - this only hides UI the role cannot use.
 */
export const NAV_MODULES: NavModule[] = [
  {
    id: "dashboard",
    title: null,
    icon: "dashboard",
    items: [
      { href: "/admin", label: "Přehled", icon: "dashboard", roles: ["owner", "admin", "trainer", "accountant", "viewer"] },
    ],
  },
  {
    id: "provoz",
    title: "Provoz",
    icon: "operations",
    items: [
      { href: "/admin/rozvrh", label: "Rozvrh", icon: "schedule", roles: ["owner", "admin", "trainer", "pr"] },
      { href: "/admin/dochazka", label: "Docházka", icon: "attendance", roles: ["owner", "admin", "trainer"] },
      { href: "/admin/zaznamy", label: "Záznamy z lekcí", icon: "lessonlog", roles: ["owner", "admin", "trainer"] },
      { href: "/admin/smeny", label: "Směny", icon: "shifts", roles: ["owner", "admin", "trainer", "pr"] },
      { href: "/admin/pr-plan", label: "PR plán", icon: "prplan", roles: ["owner", "admin", "pr"] },
      { href: "/admin/vykazy", label: "Výkazy práce", icon: "worklog", roles: ["owner", "admin", "trainer", "pr", "accountant"] },
      { href: "/admin/mista-prehled", label: "Místa konání", icon: "locations", roles: ["pr"] },
    ],
  },
  {
    id: "ucastnici",
    title: "Účastníci",
    icon: "participants",
    items: [
      { href: "/admin/registrace", label: "Registrace", icon: "registrations", roles: ["owner", "admin", "viewer"] },
      { href: "/admin/souhlasy", label: "Souhlasy foto/video", icon: "consents", roles: ["owner", "admin", "pr"] },
      { href: "/admin/cekaci-listina", label: "Čekací listina", icon: "waitlist", roles: ["owner", "admin"] },
      { href: "/admin/fakturace", label: "Fakturace", icon: "billing", roles: ["owner", "admin", "accountant"] },
      { href: "/admin/parovani", label: "Párování plateb", icon: "matching", roles: ["owner", "admin", "accountant"] },
      { href: "/admin/emaily", label: "Odeslané e-maily", icon: "mail", roles: ["owner", "admin"] },
      { href: "/admin/doklady", label: "Doklady", icon: "records", roles: ["owner", "admin", "accountant"] },
    ],
  },
  {
    id: "obsah",
    title: "Obsah",
    icon: "content",
    items: [
      { href: "/admin/aktuality", label: "Aktuality", icon: "articles", roles: ["owner", "admin", "pr"] },
      { href: "/admin/dokumenty", label: "Dokumenty", icon: "documents", roles: ["owner", "admin", "trainer"] },
      { href: "/admin/marketing", label: "Marketing", icon: "marketing", roles: ["owner", "admin"] },
    ],
  },
  {
    id: "aplikace",
    title: "Aplikace",
    icon: "app",
    items: [
      { href: "/admin/aplikace", label: "Přehled", icon: "dashboard", roles: ["owner", "admin"] },
      { href: "/admin/aplikace/skoly", label: "Školy", icon: "schools", roles: ["owner", "admin"] },
      { href: "/admin/aplikace/vyzvy", label: "Výzvy", icon: "challenges", roles: ["owner", "admin"] },
      { href: "/admin/aplikace/rodiny", label: "Domácnosti", icon: "families", roles: ["owner", "admin"] },
      { href: "/admin/aplikace/treninky", label: "Tréninky", icon: "workouts", roles: ["owner", "admin"] },
      { href: "/admin/aplikace/nahlaseni", label: "Nahlášený obsah", icon: "reports", roles: ["owner", "admin"] },
      { href: "/admin/aplikace/party", label: "Party", icon: "crews", roles: ["owner", "admin"] },
      { href: "/admin/aplikace/odmeny", label: "Odměny", icon: "rewards", roles: ["owner", "admin"] },
      { href: "/admin/aplikace/sponzori", label: "Sponzoři", icon: "sponsors", roles: ["owner", "admin"] },
      { href: "/admin/aplikace/satnik", label: "Šatník", icon: "wardrobe", roles: ["owner", "admin"] },
      { href: "/admin/aplikace/vydej", label: "Výdej odměn", icon: "pickup", roles: ["owner", "admin"] },
    ],
  },
  {
    id: "nastaveni",
    title: "Nastavení",
    icon: "settings",
    items: [
      { href: "/admin/programy", label: "Programy", icon: "programs", roles: ["owner", "admin"] },
      { href: "/admin/mista", label: "Místa", icon: "locations", roles: ["owner", "admin"] },
      { href: "/admin/tym", label: "Tým", icon: "team", roles: ["owner"] },
    ],
  },
];

/**
 * Sellable package each page belongs to (see backend ProductModules). Pages not listed here are
 * the always-on core: programs, places, team, registrations, consents, waitlist, e-mails.
 */
const PACK_BY_HREF: [string, string][] = [
  ["/admin/rozvrh", "schedule"],
  ["/admin/dochazka", "schedule"],
  ["/admin/zaznamy", "schedule"],
  ["/admin/smeny", "schedule"],
  ["/admin/vykazy", "schedule"],
  ["/admin/fakturace", "billing"],
  ["/admin/parovani", "billing"],
  ["/admin/doklady", "billing"],
  ["/admin/aktuality", "content"],
  ["/admin/dokumenty", "content"],
  ["/admin/marketing", "content"],
  ["/admin/pr-plan", "content"],
  ["/admin/aplikace", "app"],
];

export function packOf(href: string): string | null {
  return PACK_BY_HREF.find(([prefix]) => href === prefix || href.startsWith(prefix + "/"))?.[1] ?? null;
}

/**
 * Modules (with role-visible items) available to a role; empty modules are dropped.
 * `enabledPacks` = packages this deployment has (undefined = all, e.g. when the list is unknown).
 */
export function navModulesForRole(role: Role, enabledPacks?: string[]): NavModule[] {
  return NAV_MODULES.map((m) => ({
    ...m,
    items: m.items.filter((item) => {
      if (!item.roles.includes(role)) return false;
      const pack = packOf(item.href);
      return !pack || !enabledPacks || enabledPacks.includes(pack);
    }),
  })).filter((m) => m.items.length > 0);
}

/**
 * The item a pathname belongs to: the longest matching href, so a module's overview at
 * /admin/aplikace isn't active on /admin/aplikace/vyzvy.
 */
export function activeItemHref(items: NavItem[], pathname: string): string | null {
  let best: string | null = null;
  for (const item of items) {
    const matches =
      item.href === "/admin"
        ? pathname === "/admin"
        : pathname === item.href || pathname.startsWith(item.href + "/");
    if (matches && (!best || item.href.length > best.length)) best = item.href;
  }
  return best;
}

/** The module a given pathname belongs to (for tabs + active state). */
export function moduleForPath(pathname: string, role: Role): NavModule | null {
  const modules = navModulesForRole(role);
  // Longest matching href wins (so /admin doesn't shadow /admin/rozvrh).
  let best: { module: NavModule; len: number } | null = null;
  for (const m of modules) {
    for (const item of m.items) {
      const matches = item.href === "/admin" ? pathname === "/admin" : pathname.startsWith(item.href);
      if (matches && (!best || item.href.length > best.len)) {
        best = { module: m, len: item.href.length };
      }
    }
  }
  return best?.module ?? null;
}
