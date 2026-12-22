import { readonly, ref } from 'vue';
import type { AuthExchangeSignupRequiredData, MemberProfile, SignupContext } from '../types';

const AUTH_CHANNEL_NAME = 'wm-auth-session';

const currentMember = ref<MemberProfile | null>(null);
const signupContext = ref<SignupContext | null>(null);
const logoutSequence = ref(0);

let broadcastChannel: BroadcastChannel | null = null;

function ensureBroadcastChannel(): BroadcastChannel | null {
  if (typeof window === 'undefined' || typeof BroadcastChannel === 'undefined') {
    return null;
  }
  if (!broadcastChannel) {
    broadcastChannel = new BroadcastChannel(AUTH_CHANNEL_NAME);
    broadcastChannel.onmessage = (event: MessageEvent) => {
      if (event.data && event.data.type === 'LOGOUT') {
        currentMember.value = null;
        signupContext.value = null;
        logoutSequence.value += 1;
      }
    };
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
  currentMember.value = null;
  signupContext.value = null;
  logoutSequence.value += 1;
  if (options.broadcast) {
    ensureBroadcastChannel()?.postMessage({ type: 'LOGOUT' });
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
    setAuthenticatedMember,
    setSignupContextFromExchange,
    clearSignupContext,
    clearAuthSession,
  };
}
