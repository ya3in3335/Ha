import { createHash, randomBytes } from "node:crypto";

/** 192-bit cryptographically secure, URL-safe invitation token. Only its hash is stored. */
export function generateInviteToken(): string {
  return randomBytes(24).toString("base64url");
}

export function hashToken(token: string): string {
  return createHash("sha256").update(token, "utf8").digest("hex");
}

export function isWellFormedToken(token: unknown): token is string {
  return typeof token === "string" && /^[A-Za-z0-9_-]{20,64}$/.test(token);
}
