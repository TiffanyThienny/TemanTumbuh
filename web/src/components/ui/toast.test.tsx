import { afterEach, describe, expect, it, vi } from "vitest";
import { act, fireEvent, render, screen, within } from "@testing-library/react";
import { ToastProvider, useToast } from "./toast";

function Trigger() {
  const toast = useToast();
  return (
    <>
      <button type="button" onClick={() => toast.success("Tersimpan.")}>ok</button>
      <button type="button" onClick={() => toast.error("Gagal menyimpan.")}>gagal</button>
    </>
  );
}

describe("Toast regions (TW-10)", () => {
  it("keeps list semantics: each toast is a listitem inside a list inside its live region", () => {
    render(
      <ToastProvider>
        <Trigger />
      </ToastProvider>,
    );
    fireEvent.click(screen.getByRole("button", { name: "ok" }));
    fireEvent.click(screen.getByRole("button", { name: "gagal" }));
    const status = screen.getByRole("status");
    const alert = screen.getByRole("alert");
    expect(status).toHaveAttribute("aria-live", "polite");
    expect(alert).toHaveAttribute("aria-live", "assertive");
    expect(within(within(status).getByRole("list")).getByRole("listitem")).toHaveTextContent("Tersimpan.");
    expect(within(within(alert).getByRole("list")).getByRole("listitem")).toHaveTextContent("Gagal menyimpan.");
  });
});

describe("Toast timing (L-4 / TW-16)", () => {
  afterEach(() => {
    vi.useRealTimers();
  });

  it("closes non-error toasts after the timeout but keeps error toasts until dismissed", () => {
    vi.useFakeTimers();
    render(
      <ToastProvider>
        <Trigger />
      </ToastProvider>,
    );
    fireEvent.click(screen.getByRole("button", { name: "ok" }));
    fireEvent.click(screen.getByRole("button", { name: "gagal" }));
    act(() => {
      vi.advanceTimersByTime(60_000);
    });
    expect(screen.queryByText("Tersimpan.")).not.toBeInTheDocument();
    expect(screen.getByText("Gagal menyimpan.")).toBeInTheDocument();

    fireEvent.click(within(screen.getByRole("alert")).getByRole("button", { name: "Tutup pesan" }));
    expect(screen.queryByText("Gagal menyimpan.")).not.toBeInTheDocument();
  });
});
