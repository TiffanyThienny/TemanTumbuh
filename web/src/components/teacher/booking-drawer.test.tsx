import { afterEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import type { Booking, BookingStatus } from "@/lib/api/types";
import { ToastProvider } from "@/components/ui/toast";
import { bookingMaxDate, jakartaDateString } from "@/lib/format";
import { BookingDetailDialog } from "./booking-drawer";

vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));

afterEach(() => vi.unstubAllGlobals());

const HOUR = 3_600_000;

function booking(status: BookingStatus): Booking {
  return {
    id: "b1",
    service: { id: "s1", teacher_id: "t1", title: "Konsultasi membaca", description: "", duration_minutes: 30, price: 50000, is_active: true, is_suspended: false },
    teacher: { id: "t1", name: "Bu Sari", photo_url: null },
    parent: { id: "p1", name: "Ibu Rina" },
    start_at: new Date(Date.now() + HOUR).toISOString(),
    end_at: new Date(Date.now() + 2 * HOUR).toISOString(),
    status,
    topic_note: null,
    teacher_notes: null,
    cancel_reason: null,
    hold_expires_at: null,
    order_id: null,
    review: null,
    created_at: new Date().toISOString(),
  };
}

function renderDialog(b: Booking) {
  render(
    <ToastProvider>
      <BookingDetailDialog booking={b} onClose={vi.fn()} onChanged={vi.fn()} />
    </ToastProvider>,
  );
  const dialog = screen.getByRole("dialog", { name: "Detail konsultasi" });
  const footer = dialog.querySelector<HTMLElement>("[data-dialog-footer]")!;
  const body = dialog.querySelector<HTMLElement>("[data-dialog-body]")!;
  return { footer, body };
}

const names = (el: HTMLElement) => [...within(el).queryAllByRole("button"), ...within(el).queryAllByRole("link")].map((n) => n.textContent?.trim());

describe("BookingDetailDialog", () => {
  it("keeps only Tutup and the in-app session link in the footer of a confirmed booking", () => {
    const { footer, body } = renderDialog(booking("CONFIRMED"));
    expect(within(footer).getByRole("button", { name: "Tutup" })).toBeInTheDocument();
    const link = within(footer).getByRole("link", { name: "Buka sesi konsultasi" });
    expect(link).toHaveAttribute("href", "/teacher/consultations/b1/session");
    expect(link).not.toHaveAttribute("target");
    expect(names(footer)).toHaveLength(2);
    const more = within(body).getByRole("region", { name: "Tindakan lain" });
    for (const name of ["Batalkan", "Ubah Jadwal"]) expect(within(more).getByRole("button", { name })).toBeInTheDocument();
    // disabled-with-reason actions keep their reason in the body
    expect(within(more).getByRole("button", { name: /Tidak Hadir/ })).toHaveAccessibleName(/setelah sesi berakhir/);
    expect(within(more).getByRole("button", { name: /Tandai Selesai/ })).toHaveAttribute("aria-disabled", "true");
  });

  it("keeps Terima as the primary footer action for a waiting booking and moves Tolak to the body", () => {
    const { footer, body } = renderDialog(booking("WAITING_CONFIRMATION"));
    expect(names(footer)).toEqual(["Tutup", "Terima"]);
    const more = within(body).getByRole("region", { name: "Tindakan lain" });
    expect(within(more).getByRole("button", { name: "Tolak" })).toBeInTheDocument();
    expect(within(more).getByRole("button", { name: "Ubah Jadwal" })).toBeInTheDocument();
  });

  it("accepts without a meeting link: POST accept sends an empty body (ADR 0019)", async () => {
    const fetchMock = vi.fn(async () => new Response(JSON.stringify({ data: booking("CONFIRMED") }), { status: 200, headers: { "Content-Type": "application/json" } }));
    vi.stubGlobal("fetch", fetchMock);
    const { footer, body } = renderDialog(booking("WAITING_CONFIRMATION"));
    expect(within(body).queryByLabelText(/Tautan pertemuan/)).not.toBeInTheDocument();
    fireEvent.click(within(footer).getByRole("button", { name: "Terima" }));
    const confirmDialog = await screen.findByRole("dialog", { name: "Terima konsultasi ini?" });
    expect(within(confirmDialog).queryByRole("textbox")).not.toBeInTheDocument();
    fireEvent.click(within(confirmDialog).getByRole("button", { name: "Terima" }));
    await waitFor(() => expect(fetchMock).toHaveBeenCalled());
    const [url, init] = fetchMock.mock.calls[0] as unknown as [string, RequestInit];
    expect(url).toBe("/api/proxy/teacher/bookings/b1/accept");
    expect(init.method).toBe("POST");
    expect(JSON.parse(String(init.body))).toEqual({});
  });

  it("saves notes with PATCH teacher_notes only and shows no meeting-link field", async () => {
    const fetchMock = vi.fn(async () => new Response(JSON.stringify({ data: booking("CONFIRMED") }), { status: 200, headers: { "Content-Type": "application/json" } }));
    vi.stubGlobal("fetch", fetchMock);
    const { body } = renderDialog(booking("CONFIRMED"));
    expect(within(body).queryByLabelText(/Tautan pertemuan/)).not.toBeInTheDocument();
    expect(within(body).queryByRole("link", { name: /https?:/ })).not.toBeInTheDocument();
    fireEvent.change(within(body).getByLabelText(/^Catatan guru/), { target: { value: "Siapkan kartu huruf" } });
    fireEvent.click(within(body).getByRole("button", { name: "Simpan Catatan" }));
    await waitFor(() => expect(fetchMock).toHaveBeenCalled());
    const [url, init] = fetchMock.mock.calls[0] as unknown as [string, RequestInit];
    expect(url).toBe("/api/proxy/teacher/bookings/b1");
    expect(init.method).toBe("PATCH");
    expect(JSON.parse(String(init.body))).toEqual({ teacher_notes: "Siapkan kartu huruf" });
  });

  it("moves focus into a sub-form when it opens and back to its trigger on Batal (TW-06)", async () => {
    const { body } = renderDialog(booking("WAITING_CONFIRMATION"));
    const reschedule = within(body).getByRole("button", { name: "Ubah Jadwal" });
    reschedule.focus();
    fireEvent.click(reschedule);
    await waitFor(() => expect(within(body).getByLabelText(/^Jadwal baru \(WIB\)/)).toHaveFocus());
    fireEvent.click(within(body).getByRole("button", { name: "Batal" }));
    await waitFor(() => expect(reschedule).toHaveFocus());
  });

  it("never renders an external meeting link (ADR 0019)", () => {
    const { footer, body } = renderDialog(booking("CONFIRMED"));
    for (const el of [footer, body]) {
      for (const a of within(el).queryAllByRole("link")) {
        expect(a.getAttribute("href")).toMatch(/^\/teacher\//);
        expect(a).not.toHaveAttribute("target", "_blank");
      }
    }
  });

  it("shows no secondary section for a finished booking", () => {
    const { footer, body } = renderDialog(booking("COMPLETED"));
    expect(names(footer)).toEqual(["Tutup"]);
    expect(within(body).queryByRole("region", { name: "Tindakan lain" })).not.toBeInTheDocument();
  });

  it("limits the reschedule date to the booking limit and shows the server's BOOKING_TOO_FAR message (TT-032 L-6)", async () => {
    const fetchMock = vi.fn(
      async () =>
        new Response(
          JSON.stringify({ error: { code: "BOOKING_TOO_FAR", message: "Jadwal hanya bisa dipesan paling lambat 1 bulan ke depan (sampai 2027-01-02).", details: { max_date: "2027-01-02" } } }),
          { status: 422, headers: { "Content-Type": "application/json" } },
        ),
    );
    vi.stubGlobal("fetch", fetchMock);
    const { body } = renderDialog(booking("CONFIRMED"));
    fireEvent.click(within(body).getByRole("button", { name: "Ubah Jadwal" }));
    const input = within(body).getByLabelText(/^Jadwal baru \(WIB\)/);
    expect(input).toHaveAttribute("max", `${bookingMaxDate()}T23:59`);
    expect(input).toHaveAttribute("min", `${jakartaDateString()}T00:00`);

    // Beyond the limit: refused locally, no request.
    fireEvent.change(input, { target: { value: "2999-01-01T10:00" } });
    fireEvent.click(within(body).getByRole("button", { name: "Simpan Jadwal" }));
    expect(within(body).getByText(/paling lambat 1 bulan ke depan/)).toBeInTheDocument();
    expect(fetchMock).not.toHaveBeenCalled();

    // Inside the limit locally, refused by the server: its message is shown on the date field.
    const soon = `${jakartaDateString(new Date(Date.now() + 2 * 24 * HOUR))}T10:00`;
    fireEvent.change(input, { target: { value: soon } });
    fireEvent.click(within(body).getByRole("button", { name: "Simpan Jadwal" }));
    await waitFor(() => expect(within(body).getByText(/sampai 2027-01-02/)).toBeInTheDocument());
    expect(input).toHaveAttribute("aria-invalid", "true");
  });
});
