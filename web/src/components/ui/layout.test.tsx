import { describe, expect, it } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";
import { useState } from "react";
import { TabPanel, Tabs } from "./layout";

function Demo() {
  const [v, setV] = useState<"a" | "b">("a");
  return (
    <>
      <Tabs
        id="demo"
        label="Bagian"
        value={v}
        onChange={setV}
        tabs={[
          { value: "a", label: "Satu" },
          { value: "b", label: "Dua" },
        ]}
      />
      <TabPanel tabsId="demo" value={v}>
        <p>Isi {v}</p>
      </TabPanel>
    </>
  );
}

describe("Tabs + TabPanel (TW-04)", () => {
  it("links every tab to the panel and names the panel by the selected tab", () => {
    render(<Demo />);
    const panel = screen.getByRole("tabpanel", { name: "Satu" });
    for (const tab of screen.getAllByRole("tab")) expect(tab).toHaveAttribute("aria-controls", panel.id);
    expect(panel).toHaveTextContent("Isi a");

    fireEvent.keyDown(screen.getByRole("tab", { name: "Satu" }), { key: "ArrowRight" });
    expect(screen.getByRole("tab", { name: "Dua" })).toHaveAttribute("aria-selected", "true");
    expect(screen.getByRole("tab", { name: "Dua" })).toHaveFocus();
    expect(screen.getByRole("tabpanel", { name: "Dua" })).toHaveTextContent("Isi b");
  });

  it("without an id the tabs still work (no aria-controls to a missing panel)", () => {
    render(<Tabs label="Bagian" value="a" onChange={() => {}} tabs={[{ value: "a", label: "Satu" }]} />);
    expect(screen.getByRole("tab", { name: "Satu" })).not.toHaveAttribute("aria-controls");
  });
});
