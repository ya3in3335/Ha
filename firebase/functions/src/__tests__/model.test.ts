import { test } from "node:test";
import assert from "node:assert/strict";
import {
  inviteProblem, normalizeUsername, parseInviteOptions, sanitizePermissions, validateUsername, validateWorkspaceName,
} from "../lib/model";
import { generateInviteToken, hashToken, isWellFormedToken } from "../lib/tokens";
import { diffFields } from "../lib/activity";

test("valid usernames", () => {
  for (const u of ["ahmed_store", "user2026", "manager_01", "Abc"]) assert.equal(validateUsername(u), null, u);
});

test("invalid usernames", () => {
  assert.equal(validateUsername(""), "empty");
  assert.equal(validateUsername("   "), "empty");
  assert.equal(validateUsername("ab"), "too_short");
  assert.equal(validateUsername("a".repeat(21)), "too_long");
  assert.equal(validateUsername("أحمد"), "invalid_chars");
  assert.equal(validateUsername("ahmed store"), "invalid_chars");
  assert.equal(validateUsername("1ahmed"), "must_start_with_letter");
  assert.equal(validateUsername("_ahmed"), "must_start_with_letter");
  assert.equal(validateUsername("ahmed_"), "invalid_underscore");
  assert.equal(validateUsername("ah__med"), "invalid_underscore");
  assert.equal(validateUsername("admin"), "reserved");
  assert.equal(validateUsername("ADMIN"), "reserved");
  assert.equal(validateUsername("Support"), "reserved");
  assert.equal(validateUsername("system"), "reserved");
  assert.equal(validateUsername(42), "empty");
});

test("username normalisation is case-insensitive", () => {
  assert.equal(normalizeUsername(" Ahmed_Store "), "ahmed_store");
});

test("permissions are sanitised", () => {
  const p = sanitizePermissions({ editItems: true, hacked: true, deleteItems: "yes" }, "member");
  assert.equal(p.editItems, true);
  assert.equal(p.deleteItems, false);
  assert.equal((p as Record<string, unknown>).hacked, undefined);
  assert.ok(Object.values(sanitizePermissions({ editItems: false }, "admin")).every(Boolean));
});

test("invitation validity", () => {
  const now = new Date("2026-12-08T10:00:00Z");
  const base = { status: "active" as const, expiresAt: null, maxUses: null, usedCount: 0 };
  assert.equal(inviteProblem(base, now), null);
  assert.equal(inviteProblem({ ...base, status: "revoked" }, now), "revoked");
  assert.equal(inviteProblem({ ...base, expiresAt: new Date("2026-12-08T09:00:00Z") }, now), "expired");
  assert.equal(inviteProblem({ ...base, maxUses: 2, usedCount: 2 }, now), "exhausted");
  assert.equal(inviteProblem({ ...base, maxUses: 2, usedCount: 1 }, now), null);
});

test("invite options clamp", () => {
  assert.deepEqual(parseInviteOptions({}), { expiresInHours: null, maxUses: null });
  assert.deepEqual(parseInviteOptions({ expiresInHours: 48, maxUses: 5 }), { expiresInHours: 48, maxUses: 5 });
  assert.deepEqual(parseInviteOptions({ expiresInHours: -1, maxUses: 1e9 }), { expiresInHours: null, maxUses: 1000 });
});

test("tokens are random, well formed and hashed", () => {
  const a = generateInviteToken();
  const b = generateInviteToken();
  assert.notEqual(a, b);
  assert.ok(isWellFormedToken(a));
  assert.equal(hashToken(a).length, 64);
  assert.equal(isWellFormedToken("../../etc"), false);
});

test("workspace names", () => {
  assert.equal(validateWorkspaceName("  محل   المواد الغذائية "), "محل المواد الغذائية");
  assert.equal(validateWorkspaceName("a"), null);
});

test("diffFields ignores bookkeeping", () => {
  const d = diffFields({ name: "a", quantity: 1, version: 1 }, { name: "a", quantity: 2, version: 2 });
  assert.deepEqual(d.keys, ["quantity"]);
  assert.deepEqual(d.previous, { quantity: 1 });
});
