import { afterEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { ToastProvider } from "@/components/ui/toast";
import TeacherConsultationSessionPage from "./page";

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: vi.fn(), replace: vi.fn(), refresh: vi.fn(), back: vi.fn(), prefetch: vi.fn() }),
  usePathname: () => "/teacher/consultations/b1/session",
  useParams: () => ({ id: "b1" }),
}));

function json(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
}

const HOUR = 3_600_000;
const booking = {
  id: "b1",
  service: { id: "s1", teacher_id: "t1", title: "Konsultasi membaca", description: "", duration_minutes: 60, price: 50000, is_active: true, is_suspended: false },
  teacher: { id: "t1", name: "Bu Sari", photo_url: null },
  parent: { id: "p1", name: "Ibu Rina" },
  start_at: new Date(Date.now() - HOUR / 4).toISOString(),
  end_at: new Date(Date.now() + HOUR).toISOString(),
  status: "CONFIRMED",
  topic_note: null,
  teacher_notes: null,
  cancel_reason: null,
  hold_expires_at: null,
  order_id: null,
  review: null,
  created_at: new Date().toISOString(),
};
const past = {
  id: "s0",
  booking_id: "b1",
  status: "ENDED",
  started_by: "PARENT",
  started_at: "2026-12-01T03:00:00Z",
  ended_at: "2026-12-01T03:05:00Z",
  end_reason: "HEARTBEAT_TIMEOUT",
  parent_joined_at: "2026-12-01T03:00:00Z",
  teacher_joined_at: "2026-12-01T03:01:00Z",
  closes_at: "2026-12-01T04:00:00Z",
};

afterEach(() => vi.unstubAllGlobals());

describe("Teacher consultation session page", () => {
  it("loads the booking and history without starting a session, and shows read-only transcripts", async () => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL, init: RequestInit = {}) => {
      const url = new URL(String(input), "http://localhost");
      const key = `${(init.method ?? "GET").toUpperCase()} ${url.pathname}`;
      if (key === "GET /api/proxy/teacher/bookings/b1") return json(200, { data: booking });
      if (key === "GET /api/proxy/teacher/bookings/b1/sessions") return json(200, { data: [past] });
      if (key === "GET /api/proxy/consultation-sessions/s0/messages")
        return json(200, { data: [{ id: "m1", session_id: "s0", seq: 1, sender_role: "PARENT", body: "Terima kasih, Bu", created_at: "2026-12-01T03:02:00Z" }] });
      return json(404, { error: { code: "NOT_FOUND", message: key } });
    });
    vi.stubGlobal("fetch", fetchMock);
    render(
      <ToastProvider>
        <TeacherConsultationSessionPage />
      </ToastProvider>,
    );
    expect(await screen.findByRole("button", { name: "Mulai sesi konsultasi" })).toBeInTheDocument();
    const history = (await screen.findByRole("heading", { name: "Riwayat sesi" })).closest("section") as HTMLElement;
    expect(await within(history).findByText(/terputus lebih dari 30 detik/)).toBeInTheDocument();
    fireEvent.click(within(history).getByRole("button", { name: /Lihat transkrip/ }));
    const transcript = await within(history).findByRole("list", { name: /Transkrip sesi/ });
    expect(within(transcript).getByText("Terima kasih, Bu")).toBeInTheDocument();
    expect(within(history).queryByRole("textbox")).not.toBeInTheDocument();
    await waitFor(() => expect(fetchMock.mock.calls.some(([, i]) => ((i as RequestInit | undefined)?.method ?? "GET") !== "GET")).toBe(false));
    expect(screen.queryByRole("link", { name: /https?:/ })).not.toBeInTheDocument();
  });
});
