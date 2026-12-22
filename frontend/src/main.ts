import { createApp } from 'vue';
import App from './App.vue';
import { clearAuthSession, initAuthChannel } from './features/auth/composables/useAuthSession';
import { sanitizeInternalPath } from './features/auth/utils/returnTo';
import { setUnauthorizedHandler } from './lib/http';
import { initNetworkStatus, registerServiceWorker } from './lib/pwa';
import router from './router';
import './styles/main.css';

const AUTH_EXEMPT_PATHS = new Set(['/login', '/auth/callback', '/signup/member', '/seller/login']);

initAuthChannel();
initNetworkStatus();
registerServiceWorker();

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
  void router.replace({ path: '/login', query });
});

createApp(App).use(router).mount('#app');
