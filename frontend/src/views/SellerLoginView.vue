<script setup lang="ts">
import { computed, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import logoSvg from '../assets/Logo.svg';
import { UiButton } from '../components/ui';
import { buildNaverAuthorizeUrl } from '../features/auth/api/authApi';
import { resolveAuthErrorMessage, sanitizeInternalPath } from '../features/auth/utils/returnTo';

export interface SellerLoginViewProps {
  navigateToExternal?: (url: string) => void;
}

const props = withDefaults(defineProps<SellerLoginViewProps>(), {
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

function startSellerNaverAuth() {
  if (redirecting.value) {
    return;
  }
  redirecting.value = true;
  const authorizeUrl = buildNaverAuthorizeUrl('SELLER', safeReturnTo.value ?? '/seller');
  if (props.navigateToExternal) {
    props.navigateToExternal(authorizeUrl);
    return;
  }
  if (typeof window !== 'undefined') {
    window.location.assign(authorizeUrl);
  }
}

function handleGoMemberLogin() {
  const query = safeReturnTo.value ? { redirect: safeReturnTo.value } : undefined;
  void router.replace({ path: '/login', query });
}
</script>

<template>
  <section class="wm-seller-login" aria-labelledby="seller-login-heading">
    <div class="wm-seller-login__hero">
      <div class="wm-seller-login__brand" data-testid="seller-login-brand">
        <img :src="logoSvg" alt="꼬물장터" class="wm-seller-login__brand-logo" />
      </div>
      <h1 id="seller-login-heading" class="wm-seller-login__title">
        상품과 주문을<br />
        관리하세요
      </h1>
      <p class="wm-seller-login__subtitle">상품 등록부터 주문·문의 관리까지 한 번에 진행해요.</p>
    </div>

    <div
      v-if="authErrorMessage"
      class="wm-seller-login__alert"
      role="alert"
      data-testid="seller-login-error-banner"
    >
      <span class="wm-seller-login__alert-icon" aria-hidden="true">!</span>
      <p class="wm-seller-login__alert-text">{{ authErrorMessage }}</p>
    </div>

    <div class="wm-seller-login__actions">
      <UiButton
        tone="brand"
        variant="solid"
        size="large"
        block
        :loading="redirecting"
        data-testid="seller-login-naver-button"
        @click="startSellerNaverAuth"
      >
        <span class="wm-seller-login__naver-mark" aria-hidden="true">N</span>
        <span>네이버로 업체 로그인</span>
      </UiButton>

      <!-- <UiButton
        tone="neutral"
        variant="text"
        size="medium"
        block
        :disabled="redirecting"
        data-testid="seller-signup-start-button"
        @click="startSellerNaverAuth"
      >
        판매업체 가입하기
      </UiButton> -->

      <UiButton
        tone="neutral"
        variant="text"
        size="medium"
        block
        data-testid="seller-login-member-button"
        @click="handleGoMemberLogin"
      >
        일반 회원 로그인
      </UiButton>
    </div>
  </section>
</template>

<style scoped>
.wm-seller-login {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-6);
  padding-top: var(--wm-space-4);
}

.wm-seller-login__hero {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-seller-login__brand {
  display: inline-flex;
  align-items: center;
  margin: 0;
}

.wm-seller-login__brand-logo {
  display: block;
  height: 32px;
  width: auto;
}

.wm-seller-login__title {
  margin: var(--wm-space-2) 0 0;
  font-size: var(--wm-text-h1-size);
  line-height: 1.35;
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-seller-login__subtitle {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-seller-login__alert {
  display: flex;
  align-items: flex-start;
  gap: var(--wm-space-2);
  padding: var(--wm-space-3) var(--wm-space-4);
  border: 1px solid var(--wm-color-error);
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-error-surface);
}

.wm-seller-login__alert-icon {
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

.wm-seller-login__alert-text {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-seller-login__actions {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-seller-login__naver-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  margin-right: var(--wm-space-1);
  font-weight: 800;
}
</style>
