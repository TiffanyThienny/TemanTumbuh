"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";
import { notificationsApi, safeDeepLink } from "@/lib/api/notifications";
import { errorMessage } from "@/lib/api/errors";
import { useApi } from "@/lib/hooks/use-api";
import type { Notification } from "@/lib/api/types";
import { formatDateTime, formatRelative, jakartaDateString } from "@/lib/format";
import { NOTIFICATION_CATEGORY_LABELS } from "@/lib/status";
import { AsyncView, EmptyState } from "@/components/ui/states";
import { Button } from "@/components/ui/button";
import { Pagination } from "@/components/ui/pagination";
import { TabPanel, Tabs } from "@/components/ui/layout";
import { Badge } from "@/components/ui/badge";
import { useToast } from "@/components/ui/toast";
import { Icon } from "@/components/ui/icon";
import { SrOnly } from "@/components/ui/sr-only";

const CATEGORY_ICON: Record<string, string> = {
  PAYMENT: "card",
  CONSULTATION: "chat",
  MATERIAL: "book",
  ACCOUNT: "user",
  EARNINGS: "wallet",
  ADMIN: "shield",
  ANNOUNCEMENT: "flag",
};

/**
 * `headingLevel` 3 when the center sits inside a section that already has an h2 (Admin
 * notifications page "Kotak masuk"), so the day groups do not skip or repeat a level.
 */
export function NotificationCenter({ role, headingLevel = 2 }: { role: "TEACHER" | "ADMIN"; headingLevel?: 2 | 3 }) {
  const GroupHeading = headingLevel === 3 ? "h3" : "h2";
  const router = useRouter();
  const toast = useToast();
  const [filter, setFilter] = useState<"all" | "unread">("all");
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const [marking, setMarking] = useState(false);
  const state = useApi((signal) => notificationsApi.list({ page, page_size: pageSize, unread_only: filter === "unread" }, signal), [page, pageSize, filter]);

  const open = async (n: Notification) => {
    if (!n.read_at) {
      try {
        await notificationsApi.markRead(n.id);
      } catch (e) {
        toast.error(errorMessage(e));
      }
    }
    const link = safeDeepLink(n.deep_link, role);
    if (link) router.push(link);
    else state.reload();
  };

  const markAll = async () => {
    setMarking(true);
    try {
      const r = await notificationsApi.markAllRead();
      toast.success(`${r?.updated ?? 0} notifikasi ditandai dibaca.`);
      state.reload();
    } catch (e) {
      toast.error(errorMessage(e));
    } finally {
      setMarking(false);
    }
  };

  const today = jakartaDateString();

  return (
    <div>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <Tabs
          id="notification-filter"
          label="Filter notifikasi"
          value={filter}
          onChange={(v) => {
            setFilter(v);
            setPage(1);
          }}
          tabs={[
            { value: "all", label: "Semua" },
            { value: "unread", label: "Belum dibaca" },
          ]}
        />
        <Button variant="ghost" loading={marking} onClick={markAll}>
          Tandai semua dibaca
        </Button>
      </div>
      <TabPanel tabsId="notification-filter" value={filter}>
      <AsyncView
        state={state}
        isEmpty={(d) => d.data.length === 0}
        empty={<EmptyState icon="bell" title="Belum ada notifikasi" description={filter === "unread" ? "Semua notifikasi sudah dibaca." : "Notifikasi baru akan muncul di sini."} />}
      >
        {(d) => {
          const groups: { title: string; items: Notification[] }[] = [
            { title: "Hari ini", items: d.data.filter((n) => jakartaDateString(new Date(n.created_at)) === today) },
            { title: "Sebelumnya", items: d.data.filter((n) => jakartaDateString(new Date(n.created_at)) !== today) },
          ].filter((g) => g.items.length);
          return (
            <>
              {groups.map((g) => (
                <section key={g.title} className="mb-4">
                  <GroupHeading className="mb-2 text-sm font-semibold text-muted">{g.title}</GroupHeading>
                  <ul className="divide-y divide-border rounded-lg bg-surface shadow-1">
                    {g.items.map((n) => (
                      <li key={n.id}>
                        <button
                          type="button"
                          onClick={() => open(n)}
                          className={`flex w-full items-start gap-3 border-l-4 px-4 py-3 text-left hover:bg-surface-variant/60 ${n.read_at ? "border-transparent" : "border-primary"}`}
                        >
                          <span className="mt-0.5 flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-secondary-container text-on-secondary-container" aria-hidden="true">
                            <IconFor category={n.category} />
                          </span>
                          <span className="min-w-0 flex-1">
                            <span className={`block ${n.read_at ? "" : "font-bold"}`}>
                              {n.title}
                              {!n.read_at ? <SrOnly>(Belum dibaca)</SrOnly> : null}
                            </span>
                            <span className="block text-sm text-muted">{n.body}</span>
                            <span className="mt-1 flex flex-wrap items-center gap-2 text-xs text-muted">
                              <Badge tone="neutral">{NOTIFICATION_CATEGORY_LABELS[n.category] ?? n.category}</Badge>
                              <time dateTime={n.created_at} title={formatDateTime(n.created_at)}>
                                {formatRelative(n.created_at)}
                              </time>
                            </span>
                          </span>
                        </button>
                      </li>
                    ))}
                  </ul>
                </section>
              ))}
              <Pagination
                meta={d.meta}
                onPage={setPage}
                onPageSize={(s) => {
                  setPageSize(s);
                  setPage(1);
                }}
              />
            </>
          );
        }}
      </AsyncView>
      </TabPanel>
    </div>
  );
}

function IconFor({ category }: { category: string }) {
  return <Icon name={CATEGORY_ICON[category] ?? "bell"} size={18} />;
}
