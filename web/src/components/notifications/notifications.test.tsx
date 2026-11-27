import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { NotificationBell } from "./notification-bell";
import { NotificationCenter } from "./notification-center";
import { ToastProvider } from "@/components/ui/toast";

const push = vi.fn();
vi.mock("next/navigation", () => ({
  useRouter: () => ({ push, replace: vi.fn(), refresh: vi.fn(), back: vi.fn(), prefetch: vi.fn() }),
  usePathname: () => "/teacher/notifications",
}));

function json(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
}

type Handler = (url: string, init: RequestInit) => Response;
function mockFetch(routes: Record<string, Handler>) {
  const fn = vi.fn(async (input: RequestInfo | URL, init: RequestInit = {}) => {
    const url = String(input);
    const method = (init.method ?? "GET").toUpperCase();
    const path = url.split("?")[0];
    const handler = routes[`${method} ${path}`];
    if (!handler) return json(404, { error: { code: "NOT_FOUND", message: `unmocked ${method} ${path}` } });
    return handler(url, init);
  });
  vi.stubGlobal("fetch", fn);
  return fn;
}
const calls = (fn: ReturnType<typeof mockFetch>, method: string, path: string) =>
  fn.mock.calls.filter(([u, i]) => String(u).split("?")[0] === path && ((i as RequestInit)?.method ?? "GET") === method);

const notif = (id: string, read: boolean) => ({
  id,
  type: "MATERIAL_APPROVED",
  category: "MATERIAL",
  title: `Judul ${id}`,
  body: "Isi",
  deep_link: "/teacher/materials",
  data: {},
  read_at: read ? "2025-01-01T00:00:00Z" : null,
  created_at: "2025-01-01T00:00:00Z",
});

beforeEach(() => push.mockReset());
afterEach(() => vi.unstubAllGlobals());

describe("NotificationBell", () => {
  it("shows the unread count from the API with an accessible label", async () => {
    const fetch = mockFetch({
      "GET /api/proxy/notifications/unread-count": () => json(200, { data: { count: 7 } }),
    });
    render(<NotificationBell role="TEACHER" pollMs={60_000} />);
    const button = await screen.findByRole("button", { name: "Notifikasi, 7 belum dibaca" });
    expect(screen.getByTestId("unread-badge")).toHaveTextContent("7");
    expect(button).toContainElement(screen.getByTestId("unread-badge"));
    expect(calls(fetch, "GET", "/api/proxy/notifications/unread-count").length).toBeGreaterThanOrEqual(1);
  });

  it("caps the badge at 99+", async () => {
    mockFetch({ "GET /api/proxy/notifications/unread-count": () => json(200, { data: { count: 150 } }) });
    render(<NotificationBell role="ADMIN" pollMs={60_000} />);
    await screen.findByRole("button", { name: "Notifikasi, 150 belum dibaca" });
    expect(screen.getByTestId("unread-badge")).toHaveTextContent("99+");
  });

  it("hides the badge when the count is 0", async () => {
    const fetch = mockFetch({ "GET /api/proxy/notifications/unread-count": () => json(200, { data: { count: 0 } }) });
    render(<NotificationBell role="TEACHER" pollMs={60_000} />);
    await waitFor(() => expect(calls(fetch, "GET", "/api/proxy/notifications/unread-count").length).toBeGreaterThanOrEqual(1));
    expect(screen.getByRole("button", { name: "Notifikasi, tidak ada yang belum dibaca" })).toBeInTheDocument();
    expect(screen.queryByTestId("unread-badge")).not.toBeInTheDocument();
  });

  it("mark-all in the dropdown POSTs read-all and clears the badge", async () => {
    const fetch = mockFetch({
      "GET /api/proxy/notifications/unread-count": () => json(200, { data: { count: 2 } }),
      "GET /api/proxy/notifications": () => json(200, { data: [notif("n1", false), notif("n2", false)], meta: { page: 1, page_size: 5, total: 2 } }),
      "POST /api/proxy/notifications/read-all": () => json(200, { data: { updated: 2 } }),
    });
    render(<NotificationBell role="TEACHER" pollMs={60_000} />);
    fireEvent.click(await screen.findByRole("button", { name: "Notifikasi, 2 belum dibaca" }));
    await screen.findByText("Judul n1");
    fireEvent.click(screen.getByRole("button", { name: "Tandai semua dibaca" }));
    await screen.findByRole("button", { name: "Notifikasi, tidak ada yang belum dibaca" });
    expect(calls(fetch, "POST", "/api/proxy/notifications/read-all")).toHaveLength(1);
    expect(screen.queryByTestId("unread-badge")).not.toBeInTheDocument();
  });
});

describe("NotificationCenter", () => {
  it("mark all read calls POST /api/proxy/notifications/read-all, toasts and reloads", async () => {
    let listCalls = 0;
    const fetch = mockFetch({
      "GET /api/proxy/notifications": () => {
        listCalls++;
        return json(200, { data: [notif("n1", listCalls > 1)], meta: { page: 1, page_size: 20, total: 1 } });
      },
      "POST /api/proxy/notifications/read-all": () => json(200, { data: { updated: 1 } }),
    });
    render(
      <ToastProvider>
        <NotificationCenter role="TEACHER" />
      </ToastProvider>,
    );
    await screen.findByText("Judul n1");
    expect(screen.getByText("(Belum dibaca)", { exact: false })).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Tandai semua dibaca" }));

    await screen.findByText("1 notifikasi ditandai dibaca.");
    const posts = calls(fetch, "POST", "/api/proxy/notifications/read-all");
    expect(posts).toHaveLength(1);
    expect((posts[0][1] as RequestInit).credentials).toBe("same-origin");
    await waitFor(() => expect(listCalls).toBe(2));
    await waitFor(() => expect(screen.queryByText("(Belum dibaca)", { exact: false })).not.toBeInTheDocument());
  });

  it("shows an error toast when mark-all fails", async () => {
    mockFetch({
      "GET /api/proxy/notifications": () => json(200, { data: [notif("n1", false)], meta: { page: 1, page_size: 20, total: 1 } }),
      "POST /api/proxy/notifications/read-all": () => json(500, { error: { code: "INTERNAL", message: "Server bermasalah." } }),
    });
    render(
      <ToastProvider>
        <NotificationCenter role="TEACHER" />
      </ToastProvider>,
    );
    await screen.findByText("Judul n1");
    fireEvent.click(screen.getByRole("button", { name: "Tandai semua dibaca" }));
    expect(await screen.findByText("Server bermasalah.")).toBeInTheDocument();
  });

  it('uses h3 day headings and a tab panel when nested under a section heading (TW-04, TW-15)', async () => {
    mockFetch({
      'GET /api/proxy/notifications': () => json(200, { data: [notif('n1', false)], meta: { page: 1, page_size: 20, total: 1 } }),
    });
    render(
      <ToastProvider>
        <NotificationCenter role="ADMIN" headingLevel={3} />
      </ToastProvider>,
    );
    await screen.findByText('Judul n1');
    const panel = screen.getByRole('tabpanel', { name: 'Semua' });
    expect(within(panel).getAllByRole('heading', { level: 3 }).length).toBeGreaterThan(0);
    expect(within(panel).queryByRole('heading', { level: 2 })).not.toBeInTheDocument();
  });
});
