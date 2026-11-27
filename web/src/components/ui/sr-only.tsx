import type { ReactNode } from "react";

/**
 * Visually hidden text that extends an accessible name, e.g. `Ubah<SrOnly>{name}</SrOnly>` gives
 * "Ubah Kategori A". The separating space is a text node *outside* the hidden span: a leading space
 * inside the span is trimmed by accessible-name computation (dom-accessibility-api returned
 * "UbahKategori A"), and `sr-only` is absolutely positioned, so layout may collapse it too. Inside
 * flex buttons a whitespace-only text node is not rendered, so the visible label does not change.
 */
/** Screen-reader notice for links with `target="_blank"` (the change of context is announced). */
export const NEW_TAB_TEXT = "(membuka tab baru)";
export function NewTabHint() {
  return <SrOnly>{NEW_TAB_TEXT}</SrOnly>;
}

export function SrOnly({ children, gap = true }: { children: ReactNode; gap?: boolean }) {
  return (
    <>
      {gap ? " " : null}
      <span className="sr-only">{children}</span>
    </>
  );
}
