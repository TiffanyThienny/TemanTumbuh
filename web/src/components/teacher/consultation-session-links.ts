/**
 * Route of the in-app consultation chat for one booking (TT-031, ADR 0019).
 * Only the booking id is in the URL; a session id is never put in the URL or any storage, and
 * opening this page never starts or rejoins a session by itself (an explicit click is required).
 */
export function consultationSessionHref(bookingId: string): string {
  return `/teacher/consultations/${encodeURIComponent(bookingId)}/session`;
}
