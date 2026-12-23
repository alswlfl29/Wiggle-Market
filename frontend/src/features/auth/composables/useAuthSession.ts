import { readonly, ref } from 'vue';
import type { AuthExchangeSignupRequiredData, MemberProfile, SignupContext } from '../types';

const AUTH_CHANNEL_NAME = 'wm-auth-session';
const LOGOUT_STORAGE_KEY = 'wm:auth-logout';
let storageListening = false;

const currentMember = ref<MemberProfile | null>(null);
const signupContext = ref<SignupContext | null>(null);
const logoutSequence = ref(0);
const logoutRequiresRedirect = ref(false);

let broadcastChannel: BroadcastChannel | null = null;

function invalidateSession(remote = false): void {
  logoutRequiresRedirect.value = remote || currentMember.value !== null;
  currentMember.value = null;
  signupContext.value = null;
  logoutSequence.value += 1;
}

function ensureBroadcastChannel(): BroadcastChannel | null {
  if (typeof window === 'undefined') return null;
  if (!storageListening) {
    window.addEventListener('storage', (event) => {
      if (event.key === LOGOUT_STORAGE_KEY && event.newValue) invalidateSession(true);
    });
    storageListening = true;
  }
  if (!broadcastChannel && typeof BroadcastChannel !== 'undefined') {
    try {
      broadcastChannel = new BroadcastChannel(AUTH_CHANNEL_NAME);
      broadcastChannel.onmessage = (event: MessageEvent) => {
        if (event.data?.type === 'LOGOUT') invalidateSession(true);
      };
    } catch {
      // Storage events support browsers where BroadcastChannel is unavailable.
    }
  }
  return broadcastChannel;
}

export function setAuthenticatedMember(member: MemberProfile | null): void {
  currentMember.value = member;
  if (member) {
    signupContext.value = null;
  }
}

export function setSignupContextFromExchange(data: AuthExchangeSignupRequiredData): void {
  currentMember.value = null;
  signupContext.value = {
    flow: data.flow,
    expiresAt: data.expires_at,
    basic: {
      name: data.basic?.name ?? null,
      email: data.basic?.email ?? null,
      phone: data.basic?.phone ?? null,
      profile_image_url: data.basic?.profile_image_url ?? null,
    },
    missingFields: Array.isArray(data.missing_fields) ? [...data.missing_fields] : [],
    returnTo: data.return_to || '/',
  };
}

export function clearSignupContext(): void {
  signupContext.value = null;
}

export function clearAuthSession(options: { broadcast?: boolean } = {}): void {
  invalidateSession();
  if (options.broadcast !== false) {
    const channel = ensureBroadcastChannel();
    try {
      if (channel) {
        channel.postMessage({ type: 'LOGOUT' });
        return;
      }
    } catch {
      // Fall back to a storage event without persisting credentials or profile data.
    }
    try {
      window.localStorage.setItem(LOGOUT_STORAGE_KEY, `${Date.now()}:${Math.random()}`);
      window.localStorage.removeItem(LOGOUT_STORAGE_KEY);
    } catch {
      // Local cleanup still succeeds when browser storage is blocked.
    }
  }
}

export function initAuthChannel(): void {
  ensureBroadcastChannel();
}

export function useAuthSession() {
  ensureBroadcastChannel();

  return {
    currentMember: readonly(currentMember),
    signupContext: readonly(signupContext),
    logoutVersion: readonly(logoutSequence),
    logoutRequiresRedirect: readonly(logoutRequiresRedirect),
    setAuthenticatedMember,
    setSignupContextFromExchange,
    clearSignupContext,
    clearAuthSession,
  };
}
