import { describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import type { Booking, BookingStatus } from "@/lib/api/types";
import { ToastProvider } from "@/components/ui/toast";
import { BookingDetailDialog } from "./booking-drawer";

const HOUR = 3_600_000;

function booking(status: BookingStatus, meeting_url: string | null): Booking {
  return {
    id: "b1",
    service: { id: "s1", teacher_id: "t1", title: "Konsultasi membaca", description: "", duration_minutes: 30, price: 50000, is_active: true, is_suspended: false },
    teacher: { id: "t1", name: "Bu Sari", photo_url: null },
    parent: { id: "p1", name: "Ibu Rina" },
    start_at: new Date(Date.now() + HOUR).toISOString(),
    end_at: new Date(Date.now() + 2 * HOUR).toISOString(),
    status,
    topic_note: null,
    meeting_url,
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
  it("keeps only Tutup and Mulai in the footer of a confirmed booking with a meeting link", () => {
    const { footer, body } = renderDialog(booking("CONFIRMED", "https://meet.example.com/abc"));
    expect(within(footer).getByRole("button", { name: "Tutup" })).toBeInTheDocument();
    expect(within(footer).getByRole("link", { name: "Mulai (membuka tab baru)" })).toBeInTheDocument();
    expect(names(footer)).toHaveLength(2);
    const more = within(body).getByRole("region", { name: "Tindakan lain" });
    for (const name of ["Batalkan", "Ubah Jadwal"]) expect(within(more).getByRole("button", { name })).toBeInTheDocument();
    // disabled-with-reason actions keep their reason in the body
    expect(within(more).getByRole("button", { name: /Tidak Hadir/ })).toHaveAccessibleName(/setelah sesi berakhir/);
    expect(within(more).getByRole("button", { name: /Tandai Selesai/ })).toHaveAttribute("aria-disabled", "true");
  });

  it("keeps Terima as the primary footer action for a waiting booking and moves Tolak to the body", () => {
    const { footer, body } = renderDialog(booking("WAITING_CONFIRMATION", null));
    expect(names(footer)).toEqual(["Tutup", "Terima"]);
    const more = within(body).getByRole("region", { name: "Tindakan lain" });
    expect(within(more).getByRole("button", { name: "Tolak" })).toBeInTheDocument();
    expect(within(more).getByRole("button", { name: "Ubah Jadwal" })).toBeInTheDocument();
  });

  it("moves focus into a sub-form when it opens and back to its trigger on Batal (TW-06)", async () => {
    const { footer, body } = renderDialog(booking("WAITING_CONFIRMATION", null));
    const accept = within(footer).getByRole("button", { name: "Terima" });
    accept.focus();
    fireEvent.click(accept);
    const url = await within(body).findByLabelText(/^Tautan pertemuan \(https\)/);
    await waitFor(() => expect(url).toHaveFocus());
    fireEvent.click(within(body).getByRole("button", { name: "Batal" }));
    await waitFor(() => expect(accept).toHaveFocus());

    const reschedule = within(body).getByRole("button", { name: "Ubah Jadwal" });
    reschedule.focus();
    fireEvent.click(reschedule);
    await waitFor(() => expect(within(body).getByLabelText(/^Jadwal baru \(WIB\)/)).toHaveFocus());
  });

  it("announces that the meeting links open a new tab (TW-13)", () => {
    const { body } = renderDialog(booking("CONFIRMED", "https://meet.example.com/abc"));
    expect(within(body).getByRole("link", { name: "https://meet.example.com/abc (membuka tab baru)" })).toHaveAttribute("target", "_blank");
  });

  it("shows no secondary section for a finished booking", () => {
    const { footer, body } = renderDialog(booking("COMPLETED", null));
    expect(names(footer)).toEqual(["Tutup"]);
    expect(within(body).queryByRole("region", { name: "Tindakan lain" })).not.toBeInTheDocument();
  });
});
