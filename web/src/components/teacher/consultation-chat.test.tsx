import { afterEach, describe, expect, it, vi } from "vitest";
import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import type { Booking, ConsultationMessage, ConsultationSession } from "@/lib/api/types";
import { ToastProvider } from "@/components/ui/toast";
import { ConsultationChat } from "./consultation-chat";
import type { SessionDeps } from "./consultation-session";

const MIN = 60_000;

function booking(startOffsetMs = 0, durationMs = 60 * MIN): Booking {
  const start = Date.now() + startOffsetMs;
  return {
    id: "b1",
    service: { id: "s1", teacher_id: "t1", title: "Konsultasi membaca", description: "", duration_minutes: 60, price: 50000, is_active: true, is_suspended: false },
    teacher: { id: "t1", name: "Bu Sari", photo_url: null },
    parent: { id: "p1", name: "Ibu Rina" },
    start_at: new Date(start).toISOString(),
    end_at: new Date(start + durationMs).toISOString(),
    status: "CONFIRMED",
    topic_note: null,
    teacher_notes: null,
    cancel_reason: null,
    hold_expires_at: null,
    order_id: null,
    review: null,
    created_at: new Date().toISOString(),
  };
}

function session(over: Partial<ConsultationSession> = {}): ConsultationSession {
  return {
    id: "s1",
    booking_id: "b1",
    status: "ACTIVE",
    started_by: "TEACHER",
    started_at: new Date().toISOString(),
    ended_at: null,
    end_reason: null,
    parent_joined_at: null,
    teacher_joined_at: new Date().toISOString(),
    closes_at: new Date(Date.now() + 60 * MIN).toISOString(),
    ...over,
  };
}

function makeDeps() {
  return {
    startSession: vi.fn(async () => session()),
    session: vi.fn(async () => session()),
    heartbeat: vi.fn(async () => session()),
    endSession: vi.fn(async () => session({ status: "ENDED", end_reason: "ENDED_BY_TEACHER", ended_at: new Date().toISOString() })),
    messages: vi.fn(async (): Promise<ConsultationMessage[]> => []),
    sendMessage: vi.fn(
      async (_sid: string, body: string): Promise<ConsultationMessage> => ({
        id: "m1",
        session_id: "s1",
        seq: 1,
        sender_role: "TEACHER",
        body,
        created_at: new Date().toISOString(),
      }),
    ),
    endOnLeave: vi.fn(),
  } satisfies SessionDeps;
}

function renderChat(b: Booking, deps: SessionDeps, hasActiveSession = false) {
  return render(
    <ToastProvider>
      <ConsultationChat booking={b} deps={deps} hasActiveSession={hasActiveSession} />
    </ToastProvider>,
  );
}

function setVisibility(state: "hidden" | "visible") {
  Object.defineProperty(document, "visibilityState", { configurable: true, get: () => state });
  document.dispatchEvent(new Event("visibilitychange"));
}

afterEach(() => {
  setVisibility("visible");
  vi.restoreAllMocks();
});

describe("ConsultationChat", () => {
  it("never starts on mount and needs an explicit click", async () => {
    const deps = makeDeps();
    renderChat(booking(), deps);
    expect(screen.getByText("Belum dimulai")).toBeInTheDocument();
    await act(async () => {
      window.dispatchEvent(new Event("focus"));
      setVisibility("visible");
    });
    expect(deps.startSession).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Mulai sesi konsultasi" }));
    await waitFor(() => expect(deps.startSession).toHaveBeenCalledTimes(1));
    await waitFor(() => expect(screen.getByRole("textbox", { name: /^Pesan/ })).toHaveFocus());
    expect(screen.getByText("Aktif")).toBeInTheDocument();
    expect(screen.getByText(/Ibu Rina:/)).toBeInTheDocument();
    expect(screen.getByText("belum bergabung")).toBeInTheDocument();
  });

  it("renders the empty live region as soon as the chat is active, so the first incoming message is announced (L6)", async () => {
    const deps = makeDeps();
    const incoming: ConsultationMessage = { id: "p1", session_id: "s1", seq: 1, sender_role: "PARENT", body: "Halo, Bu Sari", created_at: new Date().toISOString() };
    let delivered = false;
    deps.messages.mockImplementation(async () => (delivered ? [incoming] : []));
    renderChat(booking(), deps);
    fireEvent.click(screen.getByRole("button", { name: "Mulai sesi konsultasi" }));
    await screen.findByRole("textbox", { name: /^Pesan/ });
    const log = screen.getByRole("log", { name: "Pesan sesi ini" });
    expect(log).toHaveAttribute("aria-live", "polite");
    expect(log).toBeEmptyDOMElement();
    expect(screen.getByText("Belum ada pesan.")).toBeInTheDocument();

    delivered = true;
    await waitFor(() => expect(within(log).getByText("Halo, Bu Sari")).toBeInTheDocument(), { timeout: 4000 });
    // Same element: the region existed before the message was inserted.
    expect(screen.getByRole("log", { name: "Pesan sesi ini" })).toBe(log);
    expect(screen.queryByText("Belum ada pesan.")).not.toBeInTheDocument();
  });

  it("labels the button 'Gabung sesi' when the parent already started a session", () => {
    renderChat(booking(), makeDeps(), true);
    expect(screen.getByRole("button", { name: "Gabung sesi" })).toBeInTheDocument();
  });

  it("disables the start button outside [start_at − 10 min, end_at]", () => {
    const deps = makeDeps();
    renderChat(booking(30 * MIN), deps);
    const btn = screen.getByRole("button", { name: /Mulai sesi konsultasi/ });
    expect(btn).toHaveAttribute("aria-disabled", "true");
    expect(btn).toHaveAccessibleName(/Sesi bisa dimulai mulai/);
    fireEvent.click(btn);
    expect(deps.startSession).not.toHaveBeenCalled();
  });

  it("sends with Enter, keeps Shift+Enter for a new line, and shows a 2000-character counter", async () => {
    const deps = makeDeps();
    renderChat(booking(), deps);
    fireEvent.click(screen.getByRole("button", { name: "Mulai sesi konsultasi" }));
    const input = await screen.findByRole("textbox", { name: /^Pesan/ });
    expect(input).toHaveAttribute("maxLength", "2000");
    expect(screen.getByText("0/2000")).toBeInTheDocument();

    fireEvent.keyDown(input, { key: "Enter" });
    expect(await screen.findByText("Pesan tidak boleh kosong.")).toBeInTheDocument();
    expect(deps.sendMessage).not.toHaveBeenCalled();

    fireEvent.change(input, { target: { value: "Halo Bu" } });
    fireEvent.keyDown(input, { key: "Enter", shiftKey: true });
    expect(deps.sendMessage).not.toHaveBeenCalled();
    fireEvent.keyDown(input, { key: "Enter" });
    await waitFor(() => expect(deps.sendMessage).toHaveBeenCalledWith("s1", "Halo Bu"));
    const log = screen.getByRole("log", { name: "Pesan sesi ini" });
    expect(within(log).getByText("Halo Bu")).toBeInTheDocument();
    await waitFor(() => expect(input).toHaveValue(""));
  });

  it("ends with LEFT_APP when the page is hidden, shows 'Sesi berakhir', and does not reconnect when visible", async () => {
    const deps = makeDeps();
    renderChat(booking(), deps);
    fireEvent.click(screen.getByRole("button", { name: "Mulai sesi konsultasi" }));
    await screen.findByRole("textbox", { name: /^Pesan/ });
    act(() => setVisibility("hidden"));
    expect(deps.endOnLeave).toHaveBeenCalledWith("s1");
    const heading = await screen.findByRole("heading", { name: "Sesi berakhir" });
    expect(screen.getByText(/meninggalkan halaman atau aplikasi/)).toBeInTheDocument();
    await waitFor(() => expect(heading).toHaveFocus());
    await act(async () => {
      setVisibility("visible");
      window.dispatchEvent(new Event("focus"));
      window.dispatchEvent(new Event("pageshow"));
    });
    expect(deps.startSession).toHaveBeenCalledTimes(1);
    expect(screen.queryByRole("textbox", { name: /^Pesan/ })).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Mulai sesi baru" }));
    await waitFor(() => expect(deps.startSession).toHaveBeenCalledTimes(2));
  });

  it("ends with LEFT_APP on pagehide and on unmount", async () => {
    const deps = makeDeps();
    const { unmount } = renderChat(booking(), deps);
    fireEvent.click(screen.getByRole("button", { name: "Mulai sesi konsultasi" }));
    await screen.findByRole("textbox", { name: /^Pesan/ });
    act(() => {
      window.dispatchEvent(new Event("pagehide"));
    });
    expect(deps.endOnLeave).toHaveBeenCalledTimes(1);

    fireEvent.click(await screen.findByRole("button", { name: "Mulai sesi baru" }));
    await screen.findByRole("textbox", { name: /^Pesan/ });
    unmount();
    expect(deps.endOnLeave).toHaveBeenCalledTimes(2);
  });

  it("'Akhiri sesi' asks for confirmation and sends USER_ENDED", async () => {
    const deps = makeDeps();
    renderChat(booking(), deps);
    fireEvent.click(screen.getByRole("button", { name: "Mulai sesi konsultasi" }));
    await screen.findByRole("textbox", { name: /^Pesan/ });
    fireEvent.click(screen.getByRole("button", { name: "Akhiri sesi" }));
    const dialog = await screen.findByRole("dialog", { name: "Akhiri sesi konsultasi?" });
    fireEvent.click(within(dialog).getByRole("button", { name: "Akhiri sesi" }));
    await waitFor(() => expect(deps.endSession).toHaveBeenCalledWith("s1", "USER_ENDED"));
    expect(await screen.findByText("Kamu mengakhiri sesi.")).toBeInTheDocument();
  });

  it("never stores the session id in web storage", async () => {
    const setItem = vi.spyOn(Storage.prototype, "setItem");
    const deps = makeDeps();
    renderChat(booking(), deps);
    fireEvent.click(screen.getByRole("button", { name: "Mulai sesi konsultasi" }));
    await screen.findByRole("textbox", { name: /^Pesan/ });
    expect(setItem).not.toHaveBeenCalled();
  });
});
