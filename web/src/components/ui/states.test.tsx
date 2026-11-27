import { describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";
import { AsyncView, EmptyState, ErrorState, LoadingState } from "./states";
import { ApiError } from "@/lib/api/errors";

describe("ErrorState", () => {
  it("shows the error message and calls onRetry when clicking Coba Lagi", () => {
    const onRetry = vi.fn();
    render(<ErrorState error={new ApiError(500, "INTERNAL", "Server sedang sibuk.")} onRetry={onRetry} />);
    expect(screen.getByRole("alert")).toHaveTextContent("Gagal memuat data");
    expect(screen.getByText("Server sedang sibuk.")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /Coba Lagi/ }));
    expect(onRetry).toHaveBeenCalledTimes(1);
  });

  it("hides the retry button when no handler is given", () => {
    render(<ErrorState error={new Error("x")} />);
    expect(screen.queryByRole("button", { name: /Coba Lagi/ })).not.toBeInTheDocument();
  });
});

describe("other states", () => {
  it("LoadingState is announced as busy", () => {
    const { container } = render(<LoadingState label="Memuat materi" />);
    expect(container.firstChild).toHaveAttribute("aria-busy", "true");
    expect(screen.getByText("Memuat materi")).toBeInTheDocument();
  });

  it("EmptyState renders title and description", () => {
    render(<EmptyState title="Belum ada materi" description="Tambah materi pertama." />);
    expect(screen.getByRole("heading", { name: "Belum ada materi" })).toBeInTheDocument();
    expect(screen.getByText("Tambah materi pertama.")).toBeInTheDocument();
  });

  it("AsyncView shows error with retry when there is no data", () => {
    const reload = vi.fn();
    render(
      <AsyncView state={{ data: undefined, error: new Error("Gagal"), loading: false, reload }}>{() => <p>konten</p>}</AsyncView>,
    );
    fireEvent.click(screen.getByRole("button", { name: /Coba Lagi/ }));
    expect(reload).toHaveBeenCalledTimes(1);
    expect(screen.queryByText("konten")).not.toBeInTheDocument();
  });

  it("AsyncView keeps stale data visible with an error banner", () => {
    const reload = vi.fn();
    render(
      <AsyncView state={{ data: [1], error: new Error("Putus"), loading: false, reload }}>{() => <p>konten</p>}</AsyncView>,
    );
    expect(screen.getByText("konten")).toBeInTheDocument();
    expect(screen.getByRole("alert")).toHaveTextContent("Gagal memperbarui data. Putus");
    fireEvent.click(screen.getByRole("button", { name: "Coba Lagi" }));
    expect(reload).toHaveBeenCalledTimes(1);
  });

  it("AsyncView renders the empty node", () => {
    render(
      <AsyncView state={{ data: [] as number[], error: null, loading: false, reload: vi.fn() }} isEmpty={(d) => d.length === 0} empty={<p>kosong</p>}>
        {() => <p>konten</p>}
      </AsyncView>,
    );
    expect(screen.getByText("kosong")).toBeInTheDocument();
  });
});
