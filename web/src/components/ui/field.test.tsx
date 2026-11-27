import { describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";
import { useState } from "react";
import { Checkbox, PasswordField, SearchField, Toggle } from "./field";
import { Button } from "./button";
import { StatCard, STAT_UNAVAILABLE } from "./layout";

describe("PasswordField", () => {
  it("is hidden by default and the labelled toggle shows/hides the value", () => {
    render(<PasswordField label="Kata sandi" value="rahasia1" onChange={() => {}} />);
    const input = screen.getByLabelText("Kata sandi") as HTMLInputElement;
    const toggle = screen.getByRole("button", { name: "Tampilkan kata sandi" });
    expect(input.type).toBe("password");
    expect(toggle).toHaveAttribute("aria-pressed", "false");
    fireEvent.click(toggle);
    expect(input.type).toBe("text");
    expect(toggle).toHaveAttribute("aria-pressed", "true");
    fireEvent.click(toggle);
    expect(input.type).toBe("password");
  });

  it("links the error message and marks the input invalid", () => {
    render(<PasswordField label="Kata sandi" value="" error="Kata sandi wajib diisi." onChange={() => {}} />);
    const input = screen.getByLabelText("Kata sandi");
    expect(input).toHaveAttribute("aria-invalid", "true");
    expect(input).toHaveAccessibleDescription(/Kata sandi wajib diisi/);
  });
});

describe("SearchField", () => {
  function Harness() {
    const [v, setV] = useState("apel");
    return <SearchField label="Cari materi" value={v} onValueChange={setV} />;
  }
  it("clears with the clear button and with Escape", () => {
    render(<Harness />);
    const box = screen.getByRole("searchbox", { name: "Cari materi" }) as HTMLInputElement;
    fireEvent.click(screen.getByRole("button", { name: "Hapus pencarian" }));
    expect(box.value).toBe("");
    fireEvent.change(box, { target: { value: "buku" } });
    expect(box.value).toBe("buku");
    fireEvent.keyDown(box, { key: "Escape" });
    expect(box.value).toBe("");
  });
});

describe("Checkbox and Toggle", () => {
  it("checkbox reports changes and exposes its error", () => {
    const onChange = vi.fn();
    render(<Checkbox label="Setuju" checked={false} onChange={onChange} error="Wajib disetujui." />);
    const box = screen.getByRole("checkbox", { name: "Setuju" });
    expect(box).toHaveAttribute("aria-invalid", "true");
    fireEvent.click(box);
    expect(onChange).toHaveBeenCalledWith(true);
  });

  it("switch ignores clicks while loading", () => {
    const onChange = vi.fn();
    const { rerender } = render(<Toggle label="Notifikasi email" checked={false} onChange={onChange} loading />);
    fireEvent.click(screen.getByRole("switch", { name: "Notifikasi email" }));
    expect(onChange).not.toHaveBeenCalled();
    rerender(<Toggle label="Notifikasi email" checked={false} onChange={onChange} />);
    fireEvent.click(screen.getByRole("switch", { name: "Notifikasi email" }));
    expect(onChange).toHaveBeenCalledWith(true);
  });
});

describe("Button", () => {
  it("blocks clicks while loading and announces the busy state", () => {
    const onClick = vi.fn();
    render(
      <Button loading onClick={onClick}>
        Simpan
      </Button>,
    );
    const btn = screen.getByRole("button");
    expect(btn).toHaveAttribute("aria-busy", "true");
    expect(btn).toHaveTextContent("Memproses");
    fireEvent.click(btn);
    expect(onClick).not.toHaveBeenCalled();
  });

  it("a disabled reason keeps the button focusable and explains why", () => {
    render(<Button disabledReason="Akun belum diverifikasi.">Ajukan</Button>);
    const btn = screen.getByRole("button");
    expect(btn).not.toBeDisabled();
    expect(btn).toHaveAttribute("aria-disabled", "true");
    expect(btn).toHaveTextContent("Akun belum diverifikasi.");
  });
});

describe("StatCard", () => {
  it("shows an explicit unavailable state instead of a number when data is missing", () => {
    render(<StatCard label="Pendapatan bulan ini" value={undefined} unavailableReason="Server belum menyediakan angka per bulan." />);
    expect(screen.getByText(STAT_UNAVAILABLE)).toBeInTheDocument();
    expect(screen.queryByText("0")).not.toBeInTheDocument();
  });
  it("shows the value when present (0 is a real value)", () => {
    render(<StatCard label="Materi tayang" value={0} />);
    expect(screen.getByText("0")).toBeInTheDocument();
  });
});

describe("Checkbox required marker (TW-20)", () => {
  it("shows * visually, says (wajib) to assistive tech and sets aria-required", () => {
    render(<Checkbox label="Saya setuju" required checked={false} onChange={() => {}} />);
    const box = screen.getByRole("checkbox", { name: "Saya setuju (wajib)" });
    expect(box).toHaveAttribute("aria-required", "true");
  });

  it("has no marker when not required", () => {
    render(<Checkbox label="Aktif" checked onChange={() => {}} />);
    expect(screen.getByRole("checkbox", { name: "Aktif" })).not.toHaveAttribute("aria-required");
  });
});
