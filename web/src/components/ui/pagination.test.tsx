import { describe, expect, it, vi } from "vitest";
import { render, renderHook, screen } from "@testing-library/react";
import { isPaged, ListPager, outOfRangePage, usePageRecovery } from "./pagination";

describe("ListPager", () => {
  it("shows a plain count and no pager or page-size control for a list without server meta", () => {
    // apiList fills {page:1, page_size:n, total:n} when an older backend returns a plain array without meta
    expect(isPaged({ page: 1, page_size: 3, total: 3 }, 3)).toBe(false);
    render(<ListPager meta={{ page: 1, page_size: 3, total: 3 }} count={3} onPage={vi.fn()} onPageSize={vi.fn()} />);
    expect(screen.getByText("Menampilkan semua 3")).toBeInTheDocument();
    expect(screen.queryByRole("navigation")).not.toBeInTheDocument();
    expect(screen.queryByRole("combobox")).not.toBeInTheDocument();
  });

  it("renders the full pager with the page-size control when the server paginated", () => {
    expect(isPaged({ page: 1, page_size: 20, total: 45 }, 20)).toBe(true);
    render(<ListPager meta={{ page: 1, page_size: 20, total: 45 }} count={20} onPage={vi.fn()} onPageSize={vi.fn()} />);
    expect(screen.getByRole("navigation", { name: "Navigasi halaman" })).toBeInTheDocument();
    expect(screen.getByRole("combobox")).toHaveValue("20");
    expect(screen.getByRole("button", { name: "Halaman 3" })).toBeInTheDocument();
  });
});

describe("outOfRangePage", () => {
  it("returns the last page when an empty page lies past the end", () => {
    expect(outOfRangePage({ page: 3, page_size: 20, total: 30 }, 0)).toBe(2);
    expect(outOfRangePage({ page: 9, page_size: 20, total: 5 }, 0)).toBe(1);
  });

  it("returns null when there is nothing to recover", () => {
    expect(outOfRangePage({ page: 1, page_size: 20, total: 0 }, 0)).toBeNull(); // genuinely empty
    expect(outOfRangePage({ page: 3, page_size: 20, total: 0 }, 0)).toBeNull(); // everything gone: empty state is true
    expect(outOfRangePage({ page: 2, page_size: 20, total: 30 }, 10)).toBeNull(); // rows present
    expect(outOfRangePage({ page: 2, page_size: 20, total: 30 }, 0)).toBeNull(); // within range: never loop
    expect(outOfRangePage({ page: 1, page_size: 0, total: 0 }, 0)).toBeNull(); // no-meta fallback shape
  });
});

describe("usePageRecovery", () => {
  const pastEnd = { data: [], meta: { page: 3, page_size: 20, total: 30 } };

  it("moves to the last page and reports recovery while it is pending", () => {
    const setPage = vi.fn();
    const { result } = renderHook(() => usePageRecovery(pastEnd, setPage));
    expect(setPage).toHaveBeenCalledWith(2);
    expect(result.current).toBe(true);
  });

  it("does not report recovery when the last fetch failed, so no endless skeleton sits under the error", () => {
    const setPage = vi.fn();
    const { result } = renderHook(() => usePageRecovery(pastEnd, setPage, new Error("network")));
    expect(result.current).toBe(false);
  });

  it("does nothing for a page with rows", () => {
    const setPage = vi.fn();
    const { result } = renderHook(() => usePageRecovery({ data: [1], meta: { page: 2, page_size: 20, total: 30 } }, setPage));
    expect(setPage).not.toHaveBeenCalled();
    expect(result.current).toBe(false);
  });
});
