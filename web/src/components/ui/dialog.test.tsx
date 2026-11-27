import { describe, expect, it, vi } from "vitest";
import { act, fireEvent, render, screen } from "@testing-library/react";
import { useState } from "react";
import { ConfirmDialog, Dialog, type ConfirmOptions } from "./dialog";
import { TextField } from "./field";

function ConfirmHarness({ options }: { options: ConfirmOptions }) {
  const [open, setOpen] = useState<ConfirmOptions | null>(null);
  return (
    <>
      <button type="button" onClick={() => setOpen(options)}>
        Hapus materi
      </button>
      <ConfirmDialog options={open} onClose={() => setOpen(null)} />
    </>
  );
}

describe("ConfirmDialog", () => {
  it("focuses Batal for destructive actions, Esc cancels and focus returns to the trigger", () => {
    const onConfirm = vi.fn();
    render(<ConfirmHarness options={{ title: "Hapus materi ini?", description: "Tidak bisa dibatalkan.", confirmLabel: "Hapus", destructive: true, onConfirm }} />);
    const trigger = screen.getByRole("button", { name: "Hapus materi" });
    trigger.focus();
    fireEvent.click(trigger);
    const dialog = screen.getByRole("dialog", { name: "Hapus materi ini?" });
    expect(dialog).toHaveAttribute("aria-modal", "true");
    expect(dialog).toHaveAccessibleDescription("Tidak bisa dibatalkan.");
    expect(screen.getByRole("button", { name: "Batal" })).toHaveFocus();
    fireEvent.keyDown(document, { key: "Escape" });
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    expect(onConfirm).not.toHaveBeenCalled();
    expect(trigger).toHaveFocus();
  });

  it("traps Tab inside the dialog", () => {
    render(<ConfirmHarness options={{ title: "Hapus?", description: "x", confirmLabel: "Hapus", destructive: true, onConfirm: vi.fn() }} />);
    fireEvent.click(screen.getByRole("button", { name: "Hapus materi" }));
    const confirm = screen.getByRole("button", { name: "Hapus" });
    confirm.focus();
    fireEvent.keyDown(document, { key: "Tab" });
    expect(screen.getByRole("button", { name: "Tutup dialog" })).toHaveFocus();
    fireEvent.keyDown(document, { key: "Tab", shiftKey: true });
    expect(confirm).toHaveFocus();
  });

  it("requires the reason and runs the action only once while busy", async () => {
    let resolve!: () => void;
    const onConfirm = vi.fn(() => new Promise<void>((r) => (resolve = r)));
    render(
      <ConfirmHarness
        options={{ title: "Tolak materi?", description: "Guru akan menerima alasan.", confirmLabel: "Tolak", destructive: true, reason: { label: "Alasan" }, onConfirm }}
      />,
    );
    fireEvent.click(screen.getByRole("button", { name: "Hapus materi" }));
    fireEvent.click(screen.getByRole("button", { name: "Tolak" }));
    expect(onConfirm).not.toHaveBeenCalled();
    expect(screen.getByText(/Alasan wajib diisi/)).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText(/Alasan/), { target: { value: "Gambar buram" } });
    const action = screen.getByRole("button", { name: /Tolak|Memproses/ });
    fireEvent.click(action);
    fireEvent.click(action);
    expect(onConfirm).toHaveBeenCalledTimes(1);
    expect(onConfirm).toHaveBeenCalledWith("Gambar buram");
    await act(async () => resolve());
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
  });
});

describe("Dialog", () => {
  it("keeps focus in the field being edited when the parent re-renders (inline onClose)", () => {
    function FormHarness() {
      const [a, setA] = useState("");
      const [b, setB] = useState("");
      return (
        <Dialog open onClose={() => {}} title="Ubah data">
          <TextField label="Nama" value={a} onChange={(e) => setA(e.target.value)} />
          <TextField label="Kota" value={b} onChange={(e) => setB(e.target.value)} />
        </Dialog>
      );
    }
    render(<FormHarness />);
    expect(screen.getByLabelText("Nama")).toHaveFocus();
    const city = screen.getByLabelText("Kota");
    city.focus();
    fireEvent.change(city, { target: { value: "Bandung" } });
    expect(city).toHaveFocus();
  });

  it("pulls focus back when it lands outside the dialog and wraps Tab from <body>", () => {
    function Harness() {
      const [open, setOpen] = useState(false);
      return (
        <>
          <button type="button" onClick={() => setOpen(true)}>
            Buka
          </button>
          <button type="button">Di belakang</button>
          <Dialog open={open} onClose={() => setOpen(false)} title="Ubah data" footer={<button type="button">Simpan</button>}>
            <TextField label="Nama" value="" onChange={() => {}} />
          </Dialog>
        </>
      );
    }
    render(<Harness />);
    const trigger = screen.getByRole("button", { name: "Buka" });
    trigger.focus();
    fireEvent.click(trigger);
    const name = screen.getByLabelText("Nama");
    expect(name).toHaveFocus();

    // focus moved to the page behind (e.g. a script or a click on a stray element): it returns to
    // the element inside the dialog that last had focus, not to the close button
    screen.getByRole("button", { name: "Di belakang" }).focus();
    expect(name).toHaveFocus();

    // focus dropped to <body> (focused element unmounted): Tab and Shift+Tab re-enter the dialog
    (document.activeElement as HTMLElement).blur();
    expect(document.body).toHaveFocus();
    fireEvent.keyDown(document, { key: "Tab" });
    expect(screen.getByRole("button", { name: "Tutup dialog" })).toHaveFocus();
    (document.activeElement as HTMLElement).blur();
    fireEvent.keyDown(document, { key: "Tab", shiftKey: true });
    expect(screen.getByRole("button", { name: "Simpan" })).toHaveFocus();

    fireEvent.keyDown(document, { key: "Escape" });
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    expect(trigger).toHaveFocus();
  });

  it("lets only the top-most dialog react when a confirm opens over a form dialog", () => {
    function Nested() {
      const [outer, setOuter] = useState(true);
      const [inner, setInner] = useState(false);
      return (
        <Dialog open={outer} onClose={() => setOuter(false)} title="Form">
          <button type="button" onClick={() => setInner(true)}>
            Hapus
          </button>
          <Dialog open={inner} onClose={() => setInner(false)} title="Yakin?" footer={<button type="button">Ya</button>} />
        </Dialog>
      );
    }
    render(<Nested />);
    const open = screen.getByRole("button", { name: "Hapus" });
    open.focus();
    fireEvent.click(open);
    expect(screen.getByRole("dialog", { name: "Yakin?" })).toBeInTheDocument();
    fireEvent.keyDown(document, { key: "Escape" });
    expect(screen.queryByRole("dialog", { name: "Yakin?" })).not.toBeInTheDocument();
    expect(screen.getByRole("dialog", { name: "Form" })).toBeInTheDocument();
    expect(open).toHaveFocus();
  });

  it("restores focus to the last focused element inside, falling back to the first focusable when it is gone", () => {
    function Harness() {
      const [extra, setExtra] = useState(true);
      return (
        <>
          <button type="button">Tutup toast</button>
          <Dialog open onClose={() => {}} title="Ubah data" footer={<button type="button">Simpan</button>}>
            <TextField label="Nama" value="" onChange={() => {}} />
            {extra ? (
              <button type="button" onClick={() => setExtra(false)}>
                Sementara
              </button>
            ) : null}
            <TextField label="Kota" value="" onChange={() => {}} />
          </Dialog>
        </>
      );
    }
    render(<Harness />);
    const outside = screen.getByRole("button", { name: "Tutup toast" });
    const city = screen.getByLabelText("Kota");
    city.focus();
    outside.focus();
    expect(city).toHaveFocus();

    const temp = screen.getByRole("button", { name: "Sementara" });
    temp.focus();
    fireEvent.click(temp);
    expect(screen.queryByRole("button", { name: "Sementara" })).not.toBeInTheDocument();
    outside.focus();
    expect(screen.getByRole("button", { name: "Tutup dialog" })).toHaveFocus();
  });

  it("lets a portal menu or listbox outside the dialog keep focus", () => {
    render(
      <>
        <ul role="listbox" aria-label="Pilihan">
          <li role="option" aria-selected="false" tabIndex={0}>
            Satu
          </li>
        </ul>
        <div role="menu" aria-label="Aksi">
          <button type="button" role="menuitem">
            Ubah
          </button>
        </div>
        <Dialog open onClose={() => {}} title="Ubah data">
          <TextField label="Nama" value="" onChange={() => {}} />
        </Dialog>
      </>,
    );
    const item = screen.getByRole("menuitem", { name: "Ubah" });
    item.focus();
    expect(item).toHaveFocus();
    const option = screen.getByRole("option", { name: "Satu" });
    option.focus();
    expect(option).toHaveFocus();
  });

  it("does not let a lower dialog in the stack take focus from the top dialog", () => {
    function Stack() {
      const [inner, setInner] = useState(false);
      return (
        <>
          <Dialog open onClose={() => {}} title="Form">
            <button type="button" onClick={() => setInner(true)}>
              Hapus
            </button>
            <button type="button">Lain</button>
          </Dialog>
          <Dialog open={inner} onClose={() => setInner(false)} title="Yakin?" footer={<button type="button">Ya</button>} />
        </>
      );
    }
    render(<Stack />);
    const open = screen.getByRole("button", { name: "Hapus" });
    open.focus();
    fireEvent.click(open);
    const yes = screen.getByRole("button", { name: "Ya" });
    expect(yes).toHaveFocus();
    // programmatic focus into the lower dialog is pulled back into the top one
    screen.getByRole("button", { name: "Lain" }).focus();
    expect(yes).toHaveFocus();
    // Esc closes only the top dialog and focus returns to its trigger in the lower one
    fireEvent.keyDown(document, { key: "Escape" });
    expect(screen.queryByRole("dialog", { name: "Yakin?" })).not.toBeInTheDocument();
    expect(screen.getByRole("dialog", { name: "Form" })).toBeInTheDocument();
    expect(open).toHaveFocus();
  });
});
