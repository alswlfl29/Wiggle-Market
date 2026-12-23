<script setup lang="ts">
import { computed, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import logoSvg from '../assets/Logo.svg';
import { UiButton } from '../components/ui';
import { buildNaverAuthorizeUrl } from '../features/auth/api/authApi';
import { resolveAuthErrorMessage, sanitizeInternalPath } from '../features/auth/utils/returnTo';

export interface LoginViewProps {
  navigateToExternal?: (url: string) => void;
}

const props = withDefaults(defineProps<LoginViewProps>(), {
  navigateToExternal: undefined,
});

const route = useRoute();
const router = useRouter();

const redirecting = ref(false);

const safeReturnTo = computed(() => {
  const raw = route.query.redirect ?? route.query.return_to;
  return sanitizeInternalPath(raw);
});

const authErrorCode = computed(() => {
  const raw = route.query.auth_error ?? route.query.error;
  const value = Array.isArray(raw) ? raw[0] : raw;
  return typeof value === 'string' && value.trim().length > 0 ? value.trim() : null;
});

const authErrorMessage = computed(() => resolveAuthErrorMessage(authErrorCode.value));

function handleNaverLogin() {
  if (redirecting.value) {
    return;
  }
  redirecting.value = true;
  const authorizeUrl = buildNaverAuthorizeUrl('MEMBER', safeReturnTo.value);
  if (props.navigateToExternal) {
    props.navigateToExternal(authorizeUrl);
    return;
  }
  if (typeof window !== 'undefined') {
    window.location.assign(authorizeUrl);
  }
}

function handleBrowseAsGuest() {
  void router.replace('/');
}

function handleGoSellerLogin() {
  const query = safeReturnTo.value ? { redirect: safeReturnTo.value } : undefined;
  void router.replace({ path: '/seller/login', query });
}
</script>

<template>
  <section class="wm-login" aria-labelledby="login-heading">
    <div class="wm-login__hero">
      <div class="wm-login__brand" data-testid="login-brand">
        <img :src="logoSvg" alt="꼬물장터" class="wm-login__brand-logo" />
      </div>
      <h1 id="login-heading" class="wm-login__title">
        로그인하고<br />
        거래를 시작하세요
      </h1>
      <p class="wm-login__subtitle">쪽지와 상품 구매는 로그인이 필요해요.</p>
    </div>

    <div
      v-if="authErrorMessage"
      class="wm-login__alert"
      role="alert"
      data-testid="login-error-banner"
    >
      <span class="wm-login__alert-icon" aria-hidden="true">!</span>
      <p class="wm-login__alert-text">{{ authErrorMessage }}</p>
    </div>

    <div class="wm-login__actions">
      <UiButton
        tone="brand"
        variant="solid"
        size="large"
        block
        :loading="redirecting"
        data-testid="login-naver-button"
        @click="handleNaverLogin"
      >
        <span class="wm-login__naver-mark" aria-hidden="true">N</span>
        <span>네이버로 계속하기</span>
      </UiButton>

      <UiButton
        tone="neutral"
        variant="text"
        size="medium"
        block
        data-testid="login-guest-browse-button"
        @click="handleBrowseAsGuest"
      >
        로그인 없이 둘러보기
      </UiButton>
    </div>

    <hr class="wm-login__divider" aria-hidden="true" />

    <div class="wm-login__seller">
      <p class="wm-login__seller-question">판매업체이신가요?</p>
      <UiButton
        tone="neutral"
        variant="text"
        size="medium"
        block
        data-testid="login-seller-button"
        @click="handleGoSellerLogin"
      >
        업체 로그인 / 가입
      </UiButton>
    </div>
  </section>
</template>

<style scoped>
.wm-login {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-6);
  padding-top: var(--wm-space-4);
}

.wm-login__hero {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-login__brand {
  display: inline-flex;
  align-items: center;
  margin: 0;
}

.wm-login__brand-logo {
  display: block;
  height: 32px;
  width: auto;
}

.wm-login__title {
  margin: var(--wm-space-2) 0 0;
  font-size: var(--wm-text-h1-size);
  line-height: 1.35;
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-login__subtitle {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-login__alert {
  display: flex;
  align-items: flex-start;
  gap: var(--wm-space-2);
  padding: var(--wm-space-3) var(--wm-space-4);
  border: 1px solid var(--wm-color-error);
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-error-surface);
}

.wm-login__alert-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  margin-top: 1px;
  border-radius: var(--wm-radius-full);
  background-color: var(--wm-color-error);
  color: var(--wm-color-white);
  font-size: var(--wm-text-caption-size);
  font-weight: 700;
  flex-shrink: 0;
}

.wm-login__alert-text {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-login__actions {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-login__naver-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  margin-right: var(--wm-space-1);
  font-weight: 800;
}

.wm-login__divider {
  border: 0;
  height: 1px;
  margin: var(--wm-space-1) 0;
  background-color: var(--wm-color-line);
}

.wm-login__seller {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-login__seller-question {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}
</style>
