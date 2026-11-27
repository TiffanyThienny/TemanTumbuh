import { z } from "zod";

const time = z.string().regex(/^([01]\d|2[0-3]):[0-5]\d$/, "Format jam HH:MM, contoh 09:00.");

const toMinutes = (t: string) => {
  const [h, m] = t.split(":").map(Number);
  return h * 60 + m;
};

export const availabilityRuleSchema = z
  .object({
    weekday: z.number().int().min(0, "Hari tidak valid.").max(6, "Hari tidak valid."),
    start_time: time,
    end_time: time,
  })
  .refine((r) => toMinutes(r.end_time) > toMinutes(r.start_time), {
    path: ["end_time"],
    message: "Jam selesai harus setelah jam mulai.",
  });

export type AvailabilityRuleInput = z.infer<typeof availabilityRuleSchema>;

/** PUT /teacher/availability body: rules replace all, no overlaps on the same weekday. */
export const availabilitySchema = z
  .object({ rules: z.array(availabilityRuleSchema).max(100, "Maksimal 100 aturan.") })
  .superRefine((v, ctx) => {
    const byDay = new Map<number, { s: number; e: number; i: number }[]>();
    v.rules.forEach((r, i) => {
      const list = byDay.get(r.weekday) ?? [];
      list.push({ s: toMinutes(r.start_time), e: toMinutes(r.end_time), i });
      byDay.set(r.weekday, list);
    });
    for (const list of byDay.values()) {
      list.sort((a, b) => a.s - b.s);
      for (let k = 1; k < list.length; k++) {
        if (list[k].s < list[k - 1].e) {
          ctx.addIssue({
            code: "custom",
            path: ["rules", list[k].i, "start_time"],
            message: "Waktu bertumpuk dengan aturan lain di hari yang sama.",
          });
        }
      }
    }
  });

export type AvailabilityInput = z.infer<typeof availabilitySchema>;
