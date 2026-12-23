import { createApp, watch } from 'vue';
import App from './App.vue';
import {
  clearAuthSession,
  initAuthChannel,
  useAuthSession,
} from './features/auth/composables/useAuthSession';
import { fetchMyProfile } from './features/auth/api/authApi';
import { isApiError } from './types/apiError';
import { initAuthCleanup } from './features/auth/initAuthCleanup';
import { sanitizeInternalPath } from './features/auth/utils/returnTo';
import { setUnauthorizedHandler } from './lib/http';
import router, { isSellerRoutePath } from './router';
import './styles/main.css';

const AUTH_EXEMPT_PATHS = new Set([
  '/login',
  '/auth/callback',
  '/signup/member',
  '/signup/seller',
  '/seller/login',
]);

let profileCheck: AbortController | null = null;

initAuthChannel();
initAuthCleanup(router);
watch(
  useAuthSession().logoutVersion,
  () => {
    profileCheck?.abort();
    if (!useAuthSession().logoutRequiresRedirect.value) return;
    const current = router.currentRoute.value;
    if (AUTH_EXEMPT_PATHS.has(current.path)) return;
    const redirect = sanitizeInternalPath(current.fullPath);
    const loginPath = isSellerRoutePath(current.path) ? '/seller/login' : '/login';
    void router.replace({ path: loginPath, query: redirect ? { redirect } : {} });
  },
  { flush: 'sync' },
);

setUnauthorizedHandler((error) => {
  clearAuthSession();
  const currentRoute = router.currentRoute.value;
  if (AUTH_EXEMPT_PATHS.has(currentRoute.path)) {
    return;
  }
  const safeRedirect = sanitizeInternalPath(currentRoute.fullPath);
  const query: Record<string, string> = {
    auth_error: error.code || 'TOKEN_EXPIRED',
  };
  if (safeRedirect && safeRedirect !== '/') {
    query.redirect = safeRedirect;
  }
  const loginPath = isSellerRoutePath(currentRoute.path) ? '/seller/login' : '/login';
  void router.replace({ path: loginPath, query });
});

async function recheckAuthOnResume() {
  const auth = useAuthSession();
  if (document.visibilityState === 'hidden' || !auth.currentMember.value) return;
  profileCheck?.abort();
  const request = new AbortController();
  profileCheck = request;
  try {
    const profile = await fetchMyProfile(request.signal);
    if (!request.signal.aborted) {
      if (profile.id !== auth.currentMember.value?.id) {
        clearAuthSession({ broadcast: false });
      } else {
        auth.setAuthenticatedMember(profile);
      }
    }
  } catch (error) {
    if (!request.signal.aborted && isApiError(error) && error.status === 401) {
      clearAuthSession();
    }
  }
}
window.addEventListener('pageshow', () => void recheckAuthOnResume());
document.addEventListener('visibilitychange', () => void recheckAuthOnResume());

createApp(App).use(router).mount('#app');
