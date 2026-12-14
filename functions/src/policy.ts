export function normalizeEmail(value: unknown): string | null {
  if (typeof value !== "string") return null;
  const email = value.trim().toLowerCase();
  return email.length <= 254 && /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email) ? email : null;
}

export function isInvitationId(value: unknown): value is string {
  return typeof value === "string" && /^[a-f0-9]{48}$/.test(value);
}

export function isEventId(value: unknown): value is string {
  return typeof value === "string" &&
    /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(value);
}

export function isFcmToken(value: unknown): value is string {
  return typeof value === "string" && value.length >= 32 && value.length <= 4096 &&
    !/\s/.test(value);
}

export function maySendGuardianAlert(
  link: { ownerUid?: unknown; guardianUid?: unknown; status?: unknown } | undefined,
  callerUid: string,
  guardianUid: string
): boolean {
  return link?.ownerUid === callerUid &&
    link.guardianUid === guardianUid &&
    link.status === "accepted";
}

export function verifiedUid(
  auth: { uid?: unknown; token?: { email_verified?: unknown } } | null | undefined
): string | null {
  if (typeof auth?.uid !== "string" || auth.token?.email_verified !== true) return null;
  return auth.uid;
}
