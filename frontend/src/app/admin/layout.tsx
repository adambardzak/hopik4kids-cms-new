import { redirect } from "next/navigation";
import { getSession } from "@/lib/session";
import { navModulesForRole } from "@/lib/nav";
import { enabledPacks } from "@/lib/admin-data";
import { Sidebar } from "@/components/sidebar";
import { TooltipProvider } from "@/components/ui/tooltip";
import { ToastProvider } from "@/components/ui/toast";
import { ConfirmProvider } from "@/components/ui/confirm";
import { NavigationProgress } from "@/components/navigation-progress";

export default async function AdminLayout({ children }: { children: React.ReactNode }) {
  const session = await getSession();
  if (!session) redirect("/login");

  const modules = navModulesForRole(session.role, await enabledPacks());

  return (
    <ToastProvider>
      <ConfirmProvider>
        <TooltipProvider delayDuration={200}>
          <NavigationProgress />
          <div className="flex h-screen flex-col overflow-hidden md:flex-row">
            <Sidebar modules={modules} session={session} />
            <main className="flex min-w-0 flex-1 flex-col overflow-auto bg-[var(--canvas)]">
              <div className="mx-auto flex w-full max-w-[1400px] flex-1 flex-col p-4 pb-12 md:p-8 md:pb-14">{children}</div>
            </main>
          </div>
        </TooltipProvider>
      </ConfirmProvider>
    </ToastProvider>
  );
}
