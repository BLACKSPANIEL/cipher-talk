import { writable } from 'svelte/store';
import {
  adminCapabilities,
  restoreSession,
  signIn,
  signOut
} from '../lib/supabase.js';

export const session = writable(null);
export const capabilities = writable(null);
export const booting = writable(true);
export const authBusy = writable(false);
export const accessDenied = writable(false);

export async function initSession() {
  booting.set(true);
  try {
    const restored = await restoreSession();
    if (!restored) return;

    let caps = null;
    try {
      caps = await adminCapabilities();
    } catch {
      await signOut();
      return;
    }

    if (!caps?.is_staff) {
      capabilities.set(caps);
      accessDenied.set(true);
      await signOut();
      return;
    }

    session.set(restored);
    capabilities.set(caps);
  } finally {
    booting.set(false);
  }
}

export async function loginWithPassword(email, password) {
  authBusy.set(true);
  try {
    const nextSession = await signIn(email, password);

    let caps = null;
    try {
      caps = await adminCapabilities();
    } catch (error) {
      await signOut();
      throw error;
    }

    capabilities.set(caps);

    if (!caps?.is_staff) {
      await signOut();
      accessDenied.set(true);
      return { ok: false, reason: 'not_staff' };
    }

    session.set(nextSession);
    accessDenied.set(false);
    return { ok: true };
  } finally {
    authBusy.set(false);
  }
}

export async function logout() {
  await signOut();
  session.set(null);
  capabilities.set(null);
  accessDenied.set(false);
}

export function leaveDeniedScreen() {
  accessDenied.set(false);
  capabilities.set(null);
}

export async function reloadCapabilities() {
  const caps = await adminCapabilities();
  capabilities.set(caps);
  return caps;
}
