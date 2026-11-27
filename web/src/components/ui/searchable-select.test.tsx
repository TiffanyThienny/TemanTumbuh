import { describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";
import { useState } from "react";
import { SearchableSelect, filterOptions, type SelectOption } from "./searchable-select";
import { computePlacement } from "./popover";

const OPTIONS: SelectOption[] = [
  { value: "num", label: "Angka" },
  { value: "let", label: "Huruf" },
  { value: "voc", label: "Kosakata", disabled: true },
  { value: "obj", label: "Benda" },
];

function Harness({ onChange }: { onChange?: (v: string) => void }) {
  const [v, setV] = useState("");
  return (
    <SearchableSelect
      label="Kategori"
      options={OPTIONS}
      value={v}
      onChange={(x) => {
        setV(x);
        onChange?.(x);
      }}
    />
  );
}

describe("SearchableSelect keyboard behaviour", () => {
  it("opens with ArrowDown, moves with arrows (skipping disabled), selects with Enter", () => {
    const onChange = vi.fn();
    render(<Harness onChange={onChange} />);
    const box = screen.getByRole("combobox", { name: "Kategori" });
    expect(box).toHaveAttribute("aria-expanded", "false");
    fireEvent.keyDown(box, { key: "ArrowDown" });
    expect(box).toHaveAttribute("aria-expanded", "true");
    const options = screen.getAllByRole("option");
    expect(options).toHaveLength(4);
    expect(box.getAttribute("aria-activedescendant")).toBe(options[0].id);
    fireEvent.keyDown(box, { key: "ArrowDown" }); // Huruf
    fireEvent.keyDown(box, { key: "ArrowDown" }); // skips disabled Kosakata -> Benda
    expect(box.getAttribute("aria-activedescendant")).toBe(options[3].id);
    fireEvent.keyDown(box, { key: "Enter" });
    expect(onChange).toHaveBeenCalledWith("obj");
    expect(box).toHaveAttribute("aria-expanded", "false");
    expect((box as HTMLInputElement).value).toBe("Benda");
  });

  it("filters while typing and Escape closes without changing the value", () => {
    const onChange = vi.fn();
    render(<Harness onChange={onChange} />);
    const box = screen.getByRole("combobox", { name: "Kategori" });
    fireEvent.change(box, { target: { value: "hur" } });
    expect(screen.getAllByRole("option").map((o) => o.textContent)).toEqual(["Huruf"]);
    fireEvent.keyDown(box, { key: "Escape" });
    expect(box).toHaveAttribute("aria-expanded", "false");
    expect(screen.queryByRole("listbox")).not.toBeInTheDocument();
    expect(onChange).not.toHaveBeenCalled();
  });

  it("shows a friendly empty message when nothing matches", () => {
    render(<Harness />);
    const box = screen.getByRole("combobox", { name: "Kategori" });
    fireEvent.change(box, { target: { value: "zzz" } });
    expect(screen.getByText("Tidak ada pilihan yang cocok.")).toBeInTheDocument();
  });

  it("Home/End jump and ArrowUp opens on the last enabled option", () => {
    render(<Harness />);
    const box = screen.getByRole("combobox", { name: "Kategori" });
    fireEvent.keyDown(box, { key: "ArrowUp" });
    const options = screen.getAllByRole("option");
    expect(box.getAttribute("aria-activedescendant")).toBe(options[3].id);
    fireEvent.keyDown(box, { key: "Home" });
    expect(box.getAttribute("aria-activedescendant")).toBe(options[0].id);
    fireEvent.keyDown(box, { key: "End" });
    expect(box.getAttribute("aria-activedescendant")).toBe(options[3].id);
  });

  it("renders the listbox in a portal (outside clipping containers)", () => {
    const { container } = render(
      <div style={{ overflow: "hidden" }}>
        <Harness />
      </div>,
    );
    fireEvent.keyDown(screen.getByRole("combobox"), { key: "ArrowDown" });
    expect(container.querySelector('[role="listbox"]')).toBeNull();
    expect(document.body.querySelector('[role="listbox"]')).not.toBeNull();
  });
});

describe("filterOptions", () => {
  it("is case and accent insensitive", () => {
    expect(filterOptions([{ value: "1", label: "Kafé" }], "KAFE")).toHaveLength(1);
  });
});

describe("computePlacement", () => {
  const vp = { width: 400, height: 800 };
  it("opens below when there is room", () => {
    const p = computePlacement({ top: 100, bottom: 140, left: 20, right: 220, width: 200 }, vp, { preferredHeight: 288 });
    expect(p.placement).toBe("bottom");
    expect(p.style.top).toBe(144);
  });
  it("flips above near the bottom of the viewport and caps the height", () => {
    const p = computePlacement({ top: 700, bottom: 740, left: 20, right: 220, width: 200 }, vp, { preferredHeight: 288 });
    expect(p.placement).toBe("top");
    expect(p.style.maxHeight).toBe(288);
  });
  it("stays inside the viewport horizontally", () => {
    const p = computePlacement({ top: 100, bottom: 140, left: 300, right: 390, width: 90 }, vp, { preferredHeight: 200, minWidth: 200 });
    expect((p.style.left as number) + (p.style.width as number)).toBeLessThanOrEqual(vp.width - 8);
  });
});
