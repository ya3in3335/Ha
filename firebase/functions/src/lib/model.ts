/** Shared constants & pure validation logic (unit-tested in __tests__). */

export const ROLES = ["admin", "member"] as const;
export type Role = (typeof ROLES)[number];

export const PERMISSION_KEYS = [
  "createLists",
  "editLists",
  "addItems",
  "editItems",
  "deleteItems",
  "updateStatus",
  "manageBranches",
  "viewActivity",
] as const;
export type PermissionKey = (typeof PERMISSION_KEYS)[number];
export type Permissions = Record<PermissionKey, boolean>;

export const DEFAULT_MEMBER_PERMISSIONS: Permissions = {
  createLists: true,
  editLists: false,
  addItems: true,
  editItems: false,
  deleteItems: false,
  updateStatus: true,
  manageBranches: false,
  viewActivity: false,
};

export const ADMIN_PERMISSIONS: Permissions = Object.fromEntries(
  PERMISSION_KEYS.map((k) => [k, true]),
) as Permissions;

/** Normalises arbitrary client input into a complete, boolean-only permission map. */
export function sanitizePermissions(input: unknown, role: Role): Permissions {
  if (role === "admin") return { ...ADMIN_PERMISSIONS };
  const out: Permissions = { ...DEFAULT_MEMBER_PERMISSIONS };
  if (input && typeof input === "object") {
    for (const key of PERMISSION_KEYS) {
      const v = (input as Record<string, unknown>)[key];
      if (typeof v === "boolean") out[key] = v;
    }
  }
  return out;
}

export function isRole(v: unknown): v is Role {
  return typeof v === "string" && (ROLES as readonly string[]).includes(v);
}

// ── usernames ──────────────────────────────────────────────────────────────
export const USERNAME_MIN = 3;
export const USERNAME_MAX = 20;
const USERNAME_RE = /^[a-z][a-z0-9_]*$/;

export const RESERVED_USERNAMES = new Set([
  "admin", "administrator", "root", "system", "support", "help", "helpdesk", "moderator", "mod",
  "staff", "owner", "official", "security", "api", "null", "undefined", "anonymous", "user",
  "users", "jeeb", "jeebapp", "jeeb_app", "firebase", "google", "android", "test", "info",
  "contact", "billing", "settings", "invite", "invites", "workspace", "me", "you", "everyone",
]);

export type UsernameError =
  | "empty"
  | "too_short"
  | "too_long"
  | "invalid_chars"
  | "must_start_with_letter"
  | "invalid_underscore"
  | "reserved";

export function normalizeUsername(raw: string): string {
  return raw.trim().toLowerCase();
}

/** Returns null when valid. Mirrors the Android `UsernameValidator`. */
export function validateUsername(raw: unknown): UsernameError | null {
  if (typeof raw !== "string" || raw.trim().length === 0) return "empty";
  const n = normalizeUsername(raw);
  if (n.length < USERNAME_MIN) return "too_short";
  if (n.length > USERNAME_MAX) return "too_long";
  if (!/^[a-z0-9_]+$/.test(n)) return "invalid_chars";
  if (!USERNAME_RE.test(n)) return "must_start_with_letter";
  if (n.endsWith("_") || n.includes("__")) return "invalid_underscore";
  if (RESERVED_USERNAMES.has(n) || n.startsWith("admin") || n.startsWith("support")) return "reserved";
  return null;
}

export const USERNAME_ERROR_AR: Record<UsernameError, string> = {
  empty: "اسم المستخدم مطلوب",
  too_short: `اسم المستخدم يجب أن يكون ${USERNAME_MIN} أحرف على الأقل`,
  too_long: `اسم المستخدم يجب ألا يتجاوز ${USERNAME_MAX} حرفاً`,
  invalid_chars: "يسمح فقط بالأحرف الإنجليزية والأرقام والشرطة السفلية _",
  must_start_with_letter: "يجب أن يبدأ اسم المستخدم بحرف إنجليزي",
  invalid_underscore: "لا يمكن أن ينتهي بـ _ أو يحتوي على __ متتالية",
  reserved: "هذا الاسم محجوز",
};

// ── workspaces / invitations ────────────────────────────────────────────────
export function validateWorkspaceName(raw: unknown): string | null {
  if (typeof raw !== "string") return null;
  const name = raw.trim().replace(/\s+/g, " ");
  if (name.length < 2 || name.length > 60) return null;
  return name;
}

export interface InviteState {
  status: "active" | "revoked" | "exhausted";
  expiresAt: Date | null;
  maxUses: number | null;
  usedCount: number;
}

export type InviteProblem = "revoked" | "expired" | "exhausted" | null;

export function inviteProblem(inv: InviteState, now: Date): InviteProblem {
  if (inv.status === "revoked") return "revoked";
  if (inv.expiresAt && inv.expiresAt.getTime() <= now.getTime()) return "expired";
  if (inv.status === "exhausted") return "exhausted";
  if (inv.maxUses != null && inv.usedCount >= inv.maxUses) return "exhausted";
  return null;
}

export const INVITE_PROBLEM_AR: Record<Exclude<InviteProblem, null>, string> = {
  revoked: "تم إلغاء هذه الدعوة",
  expired: "انتهت صلاحية هذه الدعوة",
  exhausted: "تم استخدام هذه الدعوة بالحد الأقصى المسموح",
};

/** Clamp optional numeric options for invitations. */
export function parseInviteOptions(input: { expiresInHours?: unknown; maxUses?: unknown }): {
  expiresInHours: number | null;
  maxUses: number | null;
} {
  const h = Number(input.expiresInHours);
  const m = Number(input.maxUses);
  return {
    expiresInHours: Number.isFinite(h) && h > 0 ? Math.min(Math.floor(h), 24 * 90) : null,
    maxUses: Number.isFinite(m) && m > 0 ? Math.min(Math.floor(m), 1000) : null,
  };
}
