"use client";

import { useLayoutEffect, useState, type CSSProperties, type ReactNode, type RefObject } from "react";
import { createPortal } from "react-dom";

const GAP = 4;
const MARGIN = 8;

export interface AnchoredPosition {
  style: CSSProperties;
  placement: "bottom" | "top";
}

/**
 * Pure placement maths (exported for tests): below the anchor when it fits, otherwise above when
 * there is more room there; the height is capped to the available space and the panel is kept
 * inside the viewport horizontally.
 */
export function computePlacement(
  rect: { top: number; bottom: number; left: number; right: number; width: number },
  viewport: { width: number; height: number },
  opts: { preferredHeight: number; minWidth?: number; align?: "start" | "end" },
): AnchoredPosition {
  const below = viewport.height - rect.bottom - GAP - MARGIN;
  const above = rect.top - GAP - MARGIN;
  const placement = below >= Math.min(opts.preferredHeight, 200) || below >= above ? "bottom" : "top";
  const maxHeight = Math.max(120, Math.min(opts.preferredHeight, placement === "bottom" ? below : above));
  const width = Math.min(Math.max(rect.width, opts.minWidth ?? 0), viewport.width - MARGIN * 2);
  let left = opts.align === "end" ? rect.right - width : rect.left;
  left = Math.min(Math.max(MARGIN, left), viewport.width - width - MARGIN);
  const style: CSSProperties = { position: "fixed", left, width, maxHeight };
  if (placement === "bottom") style.top = rect.bottom + GAP;
  else style.bottom = viewport.height - rect.top + GAP;
  return { style, placement };
}

/**
 * Viewport-aware position for a floating panel anchored to `anchor`. The panel is rendered with
 * `position: fixed` in a portal, so overflow/scroll containers (tables, dialogs, cards) never clip it.
 * Recomputed on scroll (any ancestor) and resize.
 */
export function useAnchoredPosition(
  anchor: RefObject<HTMLElement | null>,
  open: boolean,
  opts: { preferredHeight?: number; minWidth?: number; align?: "start" | "end" } = {},
): AnchoredPosition {
  const { preferredHeight = 320, minWidth, align } = opts;
  const [pos, setPos] = useState<AnchoredPosition>({ style: { position: "fixed", visibility: "hidden" }, placement: "bottom" });
  useLayoutEffect(() => {
    if (!open) return;
    const update = () => {
      const el = anchor.current;
      if (!el) return;
      setPos(computePlacement(el.getBoundingClientRect(), { width: window.innerWidth, height: window.innerHeight }, { preferredHeight, minWidth, align }));
    };
    update();
    window.addEventListener("resize", update);
    window.addEventListener("scroll", update, true);
    return () => {
      window.removeEventListener("resize", update);
      window.removeEventListener("scroll", update, true);
    };
  }, [anchor, open, preferredHeight, minWidth, align]);
  return pos;
}

/** Renders children into document.body (client only). */
export function Portal({ children }: { children: ReactNode }) {
  if (typeof document === "undefined") return null;
  return createPortal(children, document.body);
}
