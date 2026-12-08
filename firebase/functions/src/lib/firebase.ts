import { initializeApp, getApps } from "firebase-admin/app";
import { getFirestore, FieldValue, Timestamp } from "firebase-admin/firestore";
import { getMessaging } from "firebase-admin/messaging";

if (getApps().length === 0) initializeApp();

export const db = getFirestore();
export const messaging = getMessaging();
export { FieldValue, Timestamp };

export const REGION = "europe-west1";

/**
 * App Check is enforced on every callable by default.
 * - Relaxed automatically inside the local Functions emulator.
 * - Can be turned off with ENFORCE_APP_CHECK=false in functions/.env — needed while the APK is
 *   side-loaded (not installed from Google Play), because Play Integrity can't attest such installs.
 *   Auth, Firestore rules and every server-side check still apply.
 */
export const ENFORCE_APP_CHECK =
  process.env.FUNCTIONS_EMULATOR !== "true" && (process.env.ENFORCE_APP_CHECK ?? "true").toLowerCase() !== "false";
