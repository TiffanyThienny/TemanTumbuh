"use client";

import { api, apiList } from "./client";
import type { Notification, NotificationPreference } from "./types";

export const notificationsApi = {
  list: (params: { page?: number; page_size?: number; unread_only?: boolean }, signal?: AbortSignal) =>
    apiList<Notification>("notifications", { ...params, unread_only: params.unread_only ? true : undefined }, signal),
  unreadCount: (signal?: AbortSignal) => api.get<{ count: number }>("notifications/unread-count", undefined, signal),
  markRead: (id: string) => api.post(`notifications/${encodeURIComponent(id)}/read`),
  markAllRead: () => api.post<{ updated: number }>("notifications/read-all"),
  preferences: () => api.get<{ items: NotificationPreference[] }>("notifications/preferences"),
  savePreferences: (items: NotificationPreference[]) => api.put<{ items: NotificationPreference[] }>("notifications/preferences", { items }),
};

/** Only same-app relative paths are followed; anything else is ignored. */
export function safeDeepLink(link: string | null | undefined, role: "TEACHER" | "ADMIN"): string | null {
  if (!link || !link.startsWith("/") || link.startsWith("//")) return null;
  const prefix = role === "TEACHER" ? "/teacher" : "/admin";
  return link === prefix || link.startsWith(prefix + "/") ? link : null;
}

export function unreadBadgeText(count: number): string | null {
  if (count <= 0) return null;
  return count > 99 ? "99+" : String(count);
}
