import { describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";
import { ApiError } from "@/lib/api/errors";
import { VideoCallPanel, isVideoChannel, videoErrorText } from "./video-call";

// TT-048 (ADR 0025): in-app video call on the Teacher web.

describe("video call rules", () => {
  it("shows video only for VIDEO_CALL and BOTH services", () => {
    expect(isVideoChannel("VIDEO_CALL")).toBe(true);
    expect(isVideoChannel("BOTH")).toBe(true);
    expect(isVideoChannel("CHAT")).toBe(false);
    expect(isVideoChannel(undefined)).toBe(false);
  });

  it("maps server errors to Indonesian texts", () => {
    expect(videoErrorText(new ApiError(503, "VIDEO_NOT_CONFIGURED", "x"))).toMatch(/belum tersedia/);
    expect(videoErrorText(new ApiError(503, "VIDEO_UNAVAILABLE", "x"))).toMatch(/tidak bisa dihubungi/);
    expect(videoErrorText(new ApiError(409, "VIDEO_NOT_AVAILABLE", "x"))).toMatch(/Chat, bukan Video Call/);
    expect(videoErrorText(new ApiError(409, "SESSION_ENDED", "x"))).toMatch(/berakhir/);
    expect(videoErrorText(new Error("boom"))).toMatch(/gagal tersambung/);
  });
});

describe("VideoCallPanel", () => {
  it("asks the backend for this session only and shows a refusal without connecting", async () => {
    const fetchVideo = vi.fn().mockRejectedValue(new ApiError(503, "VIDEO_NOT_CONFIGURED", "x"));
    render(<VideoCallPanel sessionId="s-1" parentName="Bunda Sisi" fetchVideo={fetchVideo} />);
    expect(screen.getByText(/Tidak ada tautan yang bisa dibagikan/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /Mulai video call/ }));
    expect(fetchVideo).toHaveBeenCalledWith("s-1");
    expect(await screen.findByText(/Video call belum tersedia di server ini/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Mulai video call/ })).toBeEnabled();
  });
});
