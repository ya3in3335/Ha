import { initializeApp, getApps } from "firebase-admin/app";
import { getFirestore, FieldValue, Timestamp } from "firebase-admin/firestore";
import { getMessaging } from "firebase-admin/messaging";

if (getApps().length === 0) initializeApp();

export const db = getFirestore();
export const messaging = getMessaging();
export { FieldValue, Timestamp };

export const REGION = "europe-west1";

/**
 * App Check is enforced on every callable in production.
 * It is automatically relaxed inside the local Functions emulator.
 */
export const ENFORCE_APP_CHECK = process.env.FUNCTIONS_EMULATOR !== "true";
