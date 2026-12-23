<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { UiButton, UiStateView } from '../components/ui';
import { exchangeAuthCode } from '../features/auth/api/authApi';
import {
  clearAuthSession,
  setAuthenticatedMember,
  setSignupContextFromExchange,
} from '../features/auth/composables/useAuthSession';
import {
  parseAuthCallbackLocation,
  resolveAuthErrorMessage,
  resolveReturnToForRole,
} from '../features/auth/utils/returnTo';
import { isApiError } from '../types/apiError';

const route = useRoute();
const router = useRouter();

const loading = ref(true);
const errorTitle = ref('로그인을 완료하지 못했어요');
const errorDescription = ref('인증 정보를 확인하는 중 오류가 발생했어요.');

let abortController: AbortController | null = null;
let hasProcessed = false;

function scrubCallbackUrl() {
  if (typeof window === 'undefined' || !window.history?.replaceState) {
    return;
  }
  if (window.location.hash || window.location.search) {
    window.history.replaceState(null, '', window.location.pathname);
  }
}

async function processCallback() {
  if (hasProcessed) {
    return;
  }
  hasProcessed = true;

  const rawHash = route.hash || (typeof window !== 'undefined' ? window.location.hash : '');
  const rawSearch =
    typeof window !== 'undefined' && window.location.search
      ? window.location.search
      : new URLSearchParams(
          Object.entries(route.query).flatMap(([k, v]) => (typeof v === 'string' ? [[k, v]] : [])),
        ).toString();

  const { exchangeCode, errorCode } = parseAuthCallbackLocation(rawHash, rawSearch);
  scrubCallbackUrl();

  if (errorCode) {
    clearAuthSession({ broadcast: false });
    await router.replace({ path: '/login', query: { auth_error: errorCode } });
    return;
  }

  if (!exchangeCode) {
    clearAuthSession({ broadcast: false });
    await router.replace({ path: '/login', query: { auth_error: 'OAUTH_STATE_INVALID' } });
    return;
  }

  loading.value = true;
  abortController = new AbortController();

  try {
    const result = await exchangeAuthCode(exchangeCode, abortController.signal);

    if (result.mode === 'AUTHENTICATED') {
      setAuthenticatedMember(result.member);
      const targetPath = resolveReturnToForRole(result.member.role, result.return_to);
      await router.replace(targetPath);
      return;
    }

    if (result.mode === 'SIGNUP_REQUIRED') {
      setSignupContextFromExchange(result);
      if (result.flow === 'SELLER') {
        await router.replace('/signup/seller');
        return;
      }
      await router.replace('/signup/member');
      return;
    }

    loading.value = false;
    errorTitle.value = '로그인 응답을 확인할 수 없어요';
    errorDescription.value = '잠시 후 다시 로그인해 주세요.';
  } catch (error) {
    if (isApiError(error) && error.isCanceled) {
      return;
    }
    clearAuthSession({ broadcast: false });
    loading.value = false;
    if (isApiError(error)) {
      errorTitle.value =
        error.code === 'OAUTH_EXCHANGE_EXPIRED'
          ? '인증 코드가 만료되었어요'
          : error.code === 'OAUTH_CODE_USED'
            ? '이미 사용된 인증 코드예요'
            : '로그인을 완료하지 못했어요';
      errorDescription.value =
        resolveAuthErrorMessage(error.code) ?? error.message ?? '다시 로그인해 주세요.';
    } else {
      errorTitle.value = '로그인을 완료하지 못했어요';
      errorDescription.value = '네트워크 상태를 확인한 뒤 다시 로그인해 주세요.';
    }
  }
}

function handleRetryLogin() {
  void router.replace('/login');
}

function handleBrowseAsGuest() {
  void router.replace('/');
}

onMounted(() => {
  void processCallback();
});

onBeforeUnmount(() => {
  abortController?.abort();
});
</script>

<template>
  <section class="wm-auth-callback" aria-live="polite">
    <UiStateView
      v-if="loading"
      state="loading"
      title="로그인 정보를 확인하는 중"
      description="네이버 인증 결과를 확인하고 있어요. 잠시만 기다려 주세요."
      :skeleton-count="2"
      data-testid="auth-callback-loading"
    />

    <div v-else class="wm-auth-callback__error" data-testid="auth-callback-error">
      <UiStateView
        state="error"
        :title="errorTitle"
        :description="errorDescription"
        action-label="다시 로그인하기"
        @action="handleRetryLogin"
      />
      <UiButton
        tone="neutral"
        variant="text"
        size="medium"
        block
        data-testid="auth-callback-guest-button"
        @click="handleBrowseAsGuest"
      >
        로그인 없이 둘러보기
      </UiButton>
    </div>
  </section>
</template>

<style scoped>
.wm-auth-callback {
  display: flex;
  flex-direction: column;
  justify-content: center;
  min-height: 60dvh;
  gap: var(--wm-space-4);
}

.wm-auth-callback__error {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}
</style>
