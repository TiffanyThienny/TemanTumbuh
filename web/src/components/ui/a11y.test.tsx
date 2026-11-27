import { describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";
import { readFileSync } from "node:fs";
import path from "node:path";
import { buttonClasses } from "./button";
import { FormErrorSummary, TagsField, TextField, Toggle } from "./field";
import { FilterToolbar } from "./filter-toolbar";
import { SrOnly } from "./sr-only";

describe("FormErrorSummary", () => {
  it("each entry is a link that focuses the field with that name", () => {
    render(
      <form>
        <FormErrorSummary errors={{ title: "Judul wajib diisi.", expertise: "Isi minimal satu." }} labels={{ title: "Judul", expertise: "Keahlian" }} />
        <TextField label="Judul" name="title" value="" error="Judul wajib diisi." onChange={() => {}} />
        <TagsField label="Keahlian" name="expertise" values={[]} error="Isi minimal satu." onChange={() => {}} />
      </form>,
    );
    fireEvent.click(screen.getByRole("link", { name: "Keahlian: Isi minimal satu." }));
    expect(screen.getByLabelText("Keahlian")).toHaveFocus();
    fireEvent.click(screen.getByRole("link", { name: "Judul: Judul wajib diisi." }));
    expect(screen.getByLabelText(/^Judul/)).toHaveFocus();
  });

  it("falls back to the first invalid field when no control carries the key as name", () => {
    render(
      <form>
        <FormErrorSummary errors={{ form_level: "Periksa isian." }} />
        <TextField label="Nama" value="" onChange={() => {}} />
        <TextField label="Kota" value="" error="Kota wajib diisi." onChange={() => {}} />
      </form>,
    );
    fireEvent.click(screen.getByRole("link", { name: "Periksa isian." }));
    expect(screen.getByLabelText("Kota")).toHaveFocus();
  });
});

describe("SrOnly", () => {
  it("separates the hidden words with a space outside the hidden span", () => {
    render(
      <button type="button">
        Ubah<SrOnly>Kategori A</SrOnly>
      </button>,
    );
    expect(screen.getByRole("button", { name: "Ubah Kategori A" })).toBeInTheDocument();
  });
});

describe("touch targets (W-2)", () => {
  it("chip remove and switch get the 44px hit area", () => {
    render(
      <>
        <FilterToolbar active={[{ key: "status", label: "Status: Aktif", onClear: vi.fn() }]}>
          <span />
        </FilterToolbar>
        <Toggle label="Notifikasi email" checked={false} onChange={() => {}} />
      </>,
    );
    expect(screen.getByRole("button", { name: "Hapus filter Status: Aktif" })).toHaveClass("tt-hit");
    expect(screen.getByRole("switch", { name: "Notifikasi email" })).toHaveClass("tt-hit");
  });

  it("globals.css defines the hit area and applies 44px controls on coarse pointers", () => {
    const css = readFileSync(path.join(__dirname, "..", "..", "app", "globals.css"), "utf8");
    expect(css).toMatch(/@media \(max-width: 767\.98px\), \(pointer: coarse\)/);
    expect(css).toMatch(/\.tt-hit::before\s*\{[^}]*width: max\(100%, 44px\)[^}]*height: max\(100%, 44px\)/);
  });
});

describe("pressed contrast (W-6)", () => {
  it("low-emphasis buttons darken the text while pressed (primary on neutral-container is 4.40:1)", () => {
    for (const v of ["secondary", "ghost", "text"] as const) {
      expect(buttonClasses(v)).toContain("active:text-primary-hover");
    }
  });
});
