import { describe, expect, it } from "vitest";
import { existsSync, readdirSync, readFileSync, statSync } from "node:fs";
import path from "node:path";

/**
 * TW-01 / M-1 (TT-021): every Teacher and Admin page has its own document title (WCAG 2.4.2) in the
 * form "<Page> · Dasbor Guru|Panel Admin · TemanTumbuh". The pages are client components, so titles
 * come from `metadata` in segment layouts (or a server page). This test computes the RESOLVED title
 * the way Next 16 does (`resolve-metadata.js` + `resolvers/resolve-title.js`), not just source text:
 *
 * - there is one metadata item per route segment (its layout, or nothing) plus one for the page;
 * - a title is resolved against the template stashed from the segments above it;
 * - after each item except the last two (leaf layout and page), the stashed template becomes the
 *   template of the title resolved so far. A plain string title has no template, so a layout with
 *   `title: "X"` resets the template for every page below it; `{ default, template }` sets a new one.
 */
const APP = path.resolve(import.meta.dirname);

type Title = string | { default?: string; template?: string; absolute?: string };
interface Resolved {
  absolute: string;
  template: string | null;
}

function pages(dir: string): string[] {
  return readdirSync(dir).flatMap((name) => {
    const p = path.join(dir, name);
    if (statSync(p).isDirectory()) return pages(p);
    return name === "page.tsx" ? [p] : [];
  });
}

/** The `title` of `export const metadata` in a file: a string literal or a simple object literal. */
function titleIn(file: string): Title | undefined {
  if (!existsSync(file)) return undefined;
  const src = readFileSync(file, "utf8");
  if (/generateMetadata/.test(src)) throw new Error(`${file}: generateMetadata is not modelled by this test`);
  const m = /export const metadata: Metadata = \{\s*title:\s*("([^"]*)"|\{([^}]*)\})/.exec(src);
  if (!m) return undefined;
  if (m[2] !== undefined) return m[2];
  const obj: Record<string, string> = {};
  for (const [, key, value] of m[3].matchAll(/(default|template|absolute):\s*"([^"]*)"/g)) obj[key] = value;
  return obj;
}

/** Next's `resolveTitle(title, stashedTemplate)`. */
function resolveTitle(title: Title, stashed: string | null): Resolved {
  const apply = (t: string) => (stashed ? stashed.replace(/%s/g, t) : t);
  if (typeof title === "string") return { absolute: apply(title), template: null };
  let resolved = title.default !== undefined ? apply(title.default) : "";
  if (title.absolute) resolved = title.absolute;
  return { absolute: resolved, template: title.template ?? null };
}

/** Next's merge loop over the metadata items (titles only). */
function resolveChain(items: (Title | undefined)[]): string {
  let current: Resolved | undefined;
  let stashed: string | null = null;
  items.forEach((title, i) => {
    if (title !== undefined) current = resolveTitle(title, stashed);
    if (i < items.length - 2) stashed = current?.template ?? null;
  });
  return current?.absolute ?? "";
}

/** Resolved document title of a page file: one item per segment from `app/` down, then the page. */
function resolvedTitle(page: string): string {
  const segments = path.relative(APP, path.dirname(page)).split(path.sep).filter(Boolean);
  const items: (Title | undefined)[] = [titleIn(path.join(APP, "layout.tsx"))];
  let dir = APP;
  for (const s of segments) {
    dir = path.join(dir, s);
    items.push(titleIn(path.join(dir, "layout.tsx")));
  }
  items.push(titleIn(page));
  return resolveChain(items);
}

describe("title resolution model", () => {
  it("matches Next: a plain string layout title resets the inherited template, {default, template} carries one", () => {
    const root: Title = { default: "TemanTumbuh", template: "%s · TemanTumbuh" };
    const area: Title = { default: "Dasbor Guru", template: "%s · Dasbor Guru · TemanTumbuh" };
    expect(resolveChain([root, area, "Materi", undefined])).toBe("Materi · Dasbor Guru · TemanTumbuh");
    expect(resolveChain([root, area, "Materi", "Detail Materi", undefined])).toBe("Detail Materi");
    expect(resolveChain([root, area, { default: "Materi", template: "%s · Dasbor Guru · TemanTumbuh" }, "Detail Materi", undefined])).toBe(
      "Detail Materi · Dasbor Guru · TemanTumbuh",
    );
    expect(resolveChain([root, area, undefined, "Notifikasi"])).toBe("Notifikasi · Dasbor Guru · TemanTumbuh");
  });
});

describe.each([
  ["teacher", "Dasbor Guru", { "materials/[id]": "Detail Materi", "materials/create": "Buat Materi", materials: "Materi" }],
  [
    "admin",
    "Panel Admin",
    {
      "materials/[id]": "Detail Materi",
      "teachers/[id]": "Detail Guru",
      "users/[id]": "Detail Pengguna",
      "transactions/orders/[id]": "Detail Pesanan",
      transactions: "Transaksi",
    },
  ],
] as const)("%s page titles", (area, areaTitle, nested: Record<string, string>) => {
  const root = path.join(APP, area);
  const suffix = ` · ${areaTitle} · TemanTumbuh`;
  const all = pages(root);
  const resolved = new Map(all.map((p) => [path.relative(root, path.dirname(p)).split(path.sep).join("/"), resolvedTitle(p)]));

  it("every page resolves to '<Page> · <Area> · TemanTumbuh', and the titles are distinct", () => {
    expect(all.length).toBeGreaterThan(5);
    for (const [rel, title] of resolved) {
      expect(title, `title of /${area}/${rel}`).toMatch(new RegExp(`^[^·]+${suffix.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")}$`));
    }
    expect(new Set(resolved.values()).size).toBe(resolved.size);
  });

  it("nested pages under list layouts keep the area suffix (M-1)", () => {
    for (const [rel, page] of Object.entries(nested)) {
      expect(resolved.get(rel), `/${area}/${rel}`).toBe(`${page}${suffix}`);
    }
  });
});
