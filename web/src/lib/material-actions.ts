import type { BookingStatus, MaterialStatus } from "@/lib/api/types";

/** Which teacher actions are valid per status (contract: /teacher/materials/*). */
export function teacherMaterialActions(status: MaterialStatus, salesCount: number) {
  const editable = status === "DRAFT" || status === "REJECTED" || status === "UNPUBLISHED";
  return {
    editable,
    canSubmit: editable,
    canWithdraw: status === "PENDING",
    canUnpublish: status === "APPROVED",
    canDelete: status === "DRAFT" && salesCount === 0,
  };
}

/** Which admin moderation actions are valid per status (contract: /admin/materials/*). */
export function adminMaterialActions(status: MaterialStatus) {
  return {
    canApprove: status === "PENDING",
    canReject: status === "PENDING",
    canUnpublish: status === "APPROVED",
    canRepublish: status === "UNPUBLISHED",
    canFeature: status === "APPROVED",
  };
}

/** Teacher booking actions by status and time (backend re-checks all rules). */
export function teacherBookingActions(status: BookingStatus, startAt: string, endAt: string, now = Date.now()) {
  const started = new Date(startAt).getTime() <= now;
  const ended = new Date(endAt).getTime() <= now;
  return {
    canAccept: status === "WAITING_CONFIRMATION",
    canReject: status === "WAITING_CONFIRMATION",
    canCancel: status === "CONFIRMED",
    canReschedule: status === "CONFIRMED" || status === "WAITING_CONFIRMATION",
    canComplete: status === "CONFIRMED" && started,
    completeReason: status === "CONFIRMED" && !started ? "Bisa ditandai selesai setelah sesi dimulai." : undefined,
    canNoShow: status === "CONFIRMED" && ended,
    noShowReason: status === "CONFIRMED" && !ended ? "Bisa ditandai tidak hadir setelah sesi berakhir." : undefined,
    canEditNotes: status === "CONFIRMED" || status === "WAITING_CONFIRMATION" || status === "COMPLETED",
  };
}
