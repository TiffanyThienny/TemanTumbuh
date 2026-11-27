import { describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { useState } from "react";
import { ApiError } from "@/lib/api/errors";
import { TextField } from "@/components/ui/field";
import { FormDialog } from "./form-dialog";

/** A long dialog: the invalid field is the last one, far from the footer button. */
function Demo({ onSubmit }: { onSubmit: (set: (e: Record<string, string>) => void, value: string) => Promise<boolean> }) {
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [value, setValue] = useState("");
  return (
    <FormDialog open onClose={() => {}} title="Ubah data" onSubmit={() => onSubmit(setErrors, value)} onFieldErrors={setErrors}>
      <TextField label="Pertama" defaultValue="ok" />
      <TextField label="Kedua" defaultValue="ok" />
      <TextField label="Kunci" required value={value} error={errors.key} onChange={(e) => setValue(e.target.value)} />
    </FormDialog>
  );
}

describe("FormDialog focus after a failed submit (TW-05)", () => {
  it("moves focus to the first invalid field when client validation fails", async () => {
    render(
      <Demo
        onSubmit={async (set) => {
          set({ key: "Kunci wajib diisi." });
          return false;
        }}
      />,
    );
    const dialog = screen.getByRole("dialog", { name: "Ubah data" });
    const submit = within(dialog).getByRole("button", { name: "Simpan" });
    submit.focus();
    fireEvent.click(submit);
    const field = within(dialog).getByLabelText(/^Kunci/);
    await waitFor(() => expect(field).toHaveFocus());
    expect(field).toHaveAttribute("aria-invalid", "true");
  });

  it("moves focus to a field the server rejected (422 details)", async () => {
    const onSubmit = vi.fn(async () => {
      throw new ApiError(422, "VALIDATION_ERROR", "Periksa isian.", { key: "Kunci sudah dipakai." });
    });
    render(<Demo onSubmit={onSubmit} />);
    const dialog = screen.getByRole("dialog", { name: "Ubah data" });
    fireEvent.click(within(dialog).getByRole("button", { name: "Simpan" }));
    const field = within(dialog).getByLabelText(/^Kunci/);
    await waitFor(() => expect(field).toHaveFocus());
    expect(within(dialog).getByText("Kunci sudah dipakai.")).toBeInTheDocument();
    expect(within(dialog).getByRole("alert")).toHaveTextContent("Periksa isian.");
  });

  it("keeps focus where it is when the submit is held without a field error (e.g. a confirm step)", async () => {
    render(<Demo onSubmit={async () => false} />);
    const dialog = screen.getByRole("dialog", { name: "Ubah data" });
    const submit = within(dialog).getByRole("button", { name: "Simpan" });
    submit.focus();
    fireEvent.click(submit);
    await new Promise((r) => requestAnimationFrame(() => r(null)));
    expect(submit).toHaveFocus();
  });
});
