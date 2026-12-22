<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import { UiButton, UiCheckbox, UiStateView, UiTextField } from '../components/ui';
import { signupMember } from '../features/auth/api/authApi';
import {
  clearSignupContext,
  setAuthenticatedMember,
  useAuthSession,
} from '../features/auth/composables/useAuthSession';
import type { SelectedRegion } from '../features/auth/types';
import {
  loadKakaoPostcodeScript,
  openKakaoPostcodePopup,
} from '../features/auth/utils/addressSearch';
import {
  isValidEmail,
  isValidKoreanPhone,
  normalizePhoneNumber,
  resolveReturnToForRole,
} from '../features/auth/utils/returnTo';
import { isApiError } from '../types/apiError';

const router = useRouter();
const { signupContext } = useAuthSession();

const hasValidContext = computed(
  () => signupContext.value !== null && signupContext.value.flow === 'MEMBER',
);

const missingFieldSet = computed(() => new Set(signupContext.value?.missingFields ?? []));

const isNameEditable = computed(() => {
  const ctx = signupContext.value;
  if (!ctx) {
    return false;
  }
  return !ctx.basic.name?.trim() || missingFieldSet.value.has('name');
});

const isEmailEditable = computed(() => {
  const ctx = signupContext.value;
  if (!ctx) {
    return false;
  }
  return !ctx.basic.email?.trim() || missingFieldSet.value.has('email');
});

const isPhoneEditable = computed(() => {
  const ctx = signupContext.value;
  if (!ctx) {
    return false;
  }
  return !ctx.basic.phone?.trim() || missingFieldSet.value.has('phone');
});

const hasMissingBasicInfo = computed(
  () => isNameEditable.value || isEmailEditable.value || isPhoneEditable.value,
);

const form = reactive({
  name: '',
  email: '',
  phone: '',
  nickname: '',
  termsAgreed: false,
  privacyAgreed: false,
});

const selectedRegion = ref<SelectedRegion | null>(null);
const openingRegionSearch = ref(false);
const submitting = ref(false);

onMounted(() => {
  void loadKakaoPostcodeScript().catch(() => {});
});

const bannerError = ref<{
  code: string;
  message: string;
  requiresReauth: boolean;
} | null>(null);

const fieldErrors = reactive<{
  name: string;
  email: string;
  phone: string;
  nickname: string;
  region: string;
  termsAgreed: string;
  privacyAgreed: string;
}>({
  name: '',
  email: '',
  phone: '',
  nickname: '',
  region: '',
  termsAgreed: '',
  privacyAgreed: '',
});

const allAgreed = computed({
  get: () => form.termsAgreed && form.privacyAgreed,
  set: (checked: boolean) => {
    form.termsAgreed = checked;
    form.privacyAgreed = checked;
    if (checked) {
      fieldErrors.termsAgreed = '';
      fieldErrors.privacyAgreed = '';
    }
  },
});

const regionDisplayValue = computed(() => selectedRegion.value?.displayName ?? '');

watch(
  signupContext,
  (ctx) => {
    if (!ctx || ctx.flow !== 'MEMBER') {
      return;
    }
    if (!form.name && ctx.basic.name) {
      form.name = ctx.basic.name;
    }
    if (!form.email && ctx.basic.email) {
      form.email = ctx.basic.email;
    }
    if (!form.phone && ctx.basic.phone) {
      form.phone = ctx.basic.phone;
    }
  },
  { immediate: true },
);

function clearFieldErrors() {
  fieldErrors.name = '';
  fieldErrors.email = '';
  fieldErrors.phone = '';
  fieldErrors.nickname = '';
  fieldErrors.region = '';
  fieldErrors.termsAgreed = '';
  fieldErrors.privacyAgreed = '';
}

function validateForm(): boolean {
  clearFieldErrors();
  let valid = true;

  if (!form.name.trim()) {
    fieldErrors.name = '이름을 입력해 주세요.';
    valid = false;
  }

  if (!form.email.trim()) {
    fieldErrors.email = '이메일을 입력해 주세요.';
    valid = false;
  } else if (!isValidEmail(form.email)) {
    fieldErrors.email = '올바른 이메일 형식으로 입력해 주세요.';
    valid = false;
  }

  if (!form.phone.trim()) {
    fieldErrors.phone = '휴대전화 번호를 입력해 주세요.';
    valid = false;
  } else if (!isValidKoreanPhone(form.phone)) {
    fieldErrors.phone = '휴대전화 번호는 숫자 9~11자리로 입력해 주세요.';
    valid = false;
  }

  const trimmedNickname = form.nickname.trim();
  if (!trimmedNickname) {
    fieldErrors.nickname = '닉네임을 입력해 주세요.';
    valid = false;
  } else if ([...trimmedNickname].length < 2 || [...trimmedNickname].length > 20) {
    fieldErrors.nickname = '닉네임은 2~20자로 입력해 주세요.';
    valid = false;
  }

  if (!selectedRegion.value) {
    fieldErrors.region = '도로명 주소로 활동지역을 선택해 주세요.';
    valid = false;
  }

  if (!form.termsAgreed) {
    fieldErrors.termsAgreed = '이용약관 동의는 필수입니다.';
    valid = false;
  }

  if (!form.privacyAgreed) {
    fieldErrors.privacyAgreed = '개인정보 수집 및 이용 동의는 필수입니다.';
    valid = false;
  }

  return valid;
}

function applyApiFieldErrors(
  fields: readonly { field: string; code: string; message: string }[],
): boolean {
  let mappedAny = false;
  for (const item of fields) {
    const key = item.field.trim();
    if (key === 'basic.name' || key === 'name') {
      fieldErrors.name = item.message;
      mappedAny = true;
    } else if (key === 'basic.email' || key === 'email') {
      fieldErrors.email = item.message;
      mappedAny = true;
    } else if (key === 'basic.phone' || key === 'phone') {
      fieldErrors.phone = item.message;
      mappedAny = true;
    } else if (key === 'nickname') {
      fieldErrors.nickname = item.message;
      mappedAny = true;
    } else if (key === 'region_code' || key === 'region_level' || key === 'region') {
      fieldErrors.region = item.message;
      mappedAny = true;
    } else if (key === 'terms_agreed') {
      fieldErrors.termsAgreed = item.message;
      mappedAny = true;
    } else if (key === 'privacy_agreed') {
      fieldErrors.privacyAgreed = item.message;
      mappedAny = true;
    }
  }
  return mappedAny;
}

async function handleOpenRegionSearch() {
  if (openingRegionSearch.value) {
    return;
  }
  openingRegionSearch.value = true;
  try {
    await openKakaoPostcodePopup({
      popupTitle: '활동지역 검색',
      onSelect: handleSelectRegion,
      onError(message) {
        fieldErrors.region = message;
      },
    });
  } finally {
    openingRegionSearch.value = false;
  }
}

function handleSelectRegion(region: SelectedRegion) {
  selectedRegion.value = region;
  fieldErrors.region = '';
  if (bannerError.value?.code === 'INVALID_INPUT') {
    bannerError.value = null;
  }
}

async function handleSubmit() {
  if (submitting.value || !hasValidContext.value) {
    return;
  }

  bannerError.value = null;
  if (!validateForm() || !selectedRegion.value) {
    return;
  }

  submitting.value = true;
  const currentContext = signupContext.value;

  try {
    const response = await signupMember({
      basic: {
        name: form.name.trim(),
        email: form.email.trim(),
        phone: normalizePhoneNumber(form.phone),
        ...(currentContext?.basic.profile_image_url
          ? { profile_image_url: currentContext.basic.profile_image_url }
          : {}),
      },
      nickname: form.nickname.trim(),
      region_code: selectedRegion.value.regionCode,
      region_level: selectedRegion.value.regionLevel,
      terms_agreed: form.termsAgreed,
      privacy_agreed: form.privacyAgreed,
    });

    clearSignupContext();
    setAuthenticatedMember(response.member);
    const targetPath = resolveReturnToForRole(
      response.member.role,
      response.return_to || currentContext?.returnTo,
    );
    await router.replace(targetPath);
  } catch (error) {
    if (isApiError(error)) {
      applyApiFieldErrors(error.fields);

      if (error.code === 'SIGNUP_TICKET_EXPIRED') {
        bannerError.value = {
          code: error.code,
          message:
            '가입 유효시간이 만료되었어요. 입력하신 내용은 그대로 유지되며, 다시 네이버 인증을 진행해 주세요.',
          requiresReauth: true,
        };
      } else if (error.code === 'DUPLICATE_ACCOUNT') {
        bannerError.value = {
          code: error.code,
          message:
            error.message ||
            '이미 사용 중인 정보(닉네임·이메일·휴대전화)가 있어요. 입력 내용을 확인해 주세요.',
          requiresReauth: false,
        };
      } else if (error.code === 'INVALID_INPUT') {
        bannerError.value = {
          code: error.code,
          message: error.message || '입력하신 항목을 다시 확인해 주세요.',
          requiresReauth: false,
        };
      } else {
        bannerError.value = {
          code: error.code,
          message: error.message || '회원가입을 완료하지 못했어요. 잠시 후 다시 시도해 주세요.',
          requiresReauth: false,
        };
      }
    } else {
      bannerError.value = {
        code: 'UNKNOWN_ERROR',
        message: '회원가입을 완료하지 못했어요. 네트워크 상태를 확인한 뒤 다시 시도해 주세요.',
        requiresReauth: false,
      };
    }
  } finally {
    submitting.value = false;
  }
}

function handleRestartLogin() {
  const returnTo = signupContext.value?.returnTo;
  clearSignupContext();
  void router.replace({
    path: '/login',
    query: returnTo && returnTo !== '/' ? { redirect: returnTo } : undefined,
  });
}
</script>

<template>
  <section class="wm-signup" aria-labelledby="signup-heading">
    <UiStateView
      v-if="!hasValidContext"
      state="empty"
      title="가입 인증 정보가 없어요"
      description="보안을 위해 새로고침 후에는 네이버 로그인부터 다시 진행해 주세요."
      action-label="네이버로 다시 로그인"
      data-testid="signup-no-context"
      @action="handleRestartLogin"
    />

    <form v-else class="wm-signup__form" novalidate @submit.prevent="handleSubmit">
      <div class="wm-signup__header">
        <h1 id="signup-heading" class="wm-signup__title">활동 정보를 입력해 주세요</h1>
        <p class="wm-signup__subtitle">닉네임과 활동지역을 알려주세요.</p>
      </div>

      <p
        v-if="hasMissingBasicInfo"
        class="wm-signup__notice"
        data-testid="signup-missing-basic-notice"
      >
        네이버에서 제공되지 않은 기본정보는 직접 입력해 주세요.
      </p>

      <div
        v-if="bannerError"
        class="wm-signup__error-banner"
        role="alert"
        data-testid="signup-error-banner"
      >
        <p class="wm-signup__error-text">{{ bannerError.message }}</p>
        <UiButton
          v-if="bannerError.requiresReauth"
          tone="neutral"
          variant="outlined"
          size="small"
          data-testid="signup-reauth-button"
          @click="handleRestartLogin"
        >
          네이버로 다시 인증하기
        </UiButton>
      </div>

      <div class="wm-signup__fields">
        <UiTextField
          v-model="form.name"
          name="name"
          label="이름"
          placeholder="이름을 입력해 주세요"
          :required="isNameEditable"
          :disabled="!isNameEditable"
          :error="fieldErrors.name"
          autocomplete="name"
          data-testid="signup-name-field"
          @update:model-value="fieldErrors.name = ''"
        />

        <UiTextField
          v-model="form.email"
          name="email"
          type="email"
          label="이메일"
          placeholder="sample@example.com"
          :required="isEmailEditable"
          :disabled="!isEmailEditable"
          :error="fieldErrors.email"
          autocomplete="email"
          inputmode="email"
          data-testid="signup-email-field"
          @update:model-value="fieldErrors.email = ''"
        />

        <UiTextField
          v-model="form.phone"
          name="phone"
          type="tel"
          label="휴대전화"
          placeholder="010-0000-0000"
          :required="isPhoneEditable"
          :disabled="!isPhoneEditable"
          :error="fieldErrors.phone"
          autocomplete="tel"
          inputmode="tel"
          data-testid="signup-phone-field"
          @update:model-value="fieldErrors.phone = ''"
        />

        <UiTextField
          v-model="form.nickname"
          name="nickname"
          label="닉네임"
          placeholder="닉네임을 입력해 주세요"
          required
          :maxlength="20"
          :error="fieldErrors.nickname"
          data-testid="signup-nickname-field"
          @update:model-value="fieldErrors.nickname = ''"
        />

        <div class="wm-signup__region-group">
          <UiButton
            tone="neutral"
            variant="solid"
            size="large"
            block
            :loading="openingRegionSearch"
            data-testid="signup-region-search-button"
            @click="handleOpenRegionSearch"
          >
            도로명 주소로 활동지역 찾기
          </UiButton>

          <UiTextField
            :model-value="regionDisplayValue"
            name="region"
            label="활동지역"
            placeholder="도로명 주소로 활동지역을 선택해 주세요"
            required
            readonly
            :error="fieldErrors.region"
            data-testid="signup-region-field"
          />
        </div>
      </div>

      <fieldset class="wm-signup__agreements">
        <legend class="wm-signup__agreements-title">필수 약관 동의</legend>

        <div class="wm-signup__agree-all">
          <UiCheckbox
            v-model="allAgreed"
            name="agree_all"
            label="필수 약관에 모두 동의합니다"
            data-testid="signup-agree-all"
          />
        </div>

        <div class="wm-signup__agree-items">
          <UiCheckbox
            v-model="form.termsAgreed"
            name="terms_agreed"
            label="[필수] 꼬물장터 이용약관 동의"
            required
            :error="fieldErrors.termsAgreed"
            data-testid="signup-terms-checkbox"
            @update:model-value="fieldErrors.termsAgreed = ''"
          />

          <UiCheckbox
            v-model="form.privacyAgreed"
            name="privacy_agreed"
            label="[필수] 개인정보 수집 및 이용 동의"
            required
            :error="fieldErrors.privacyAgreed"
            data-testid="signup-privacy-checkbox"
            @update:model-value="fieldErrors.privacyAgreed = ''"
          />
        </div>
      </fieldset>

      <div class="wm-signup__submit">
        <UiButton
          type="submit"
          tone="brand"
          variant="solid"
          size="large"
          block
          :loading="submitting"
          data-testid="signup-submit-button"
        >
          가입 완료
        </UiButton>
      </div>
    </form>
  </section>
</template>

<style scoped>
.wm-signup {
  display: flex;
  flex-direction: column;
  padding-bottom: var(--wm-space-6);
}

.wm-signup__form {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}

.wm-signup__header {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-signup__title {
  margin: 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-signup__subtitle {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-signup__notice {
  margin: 0;
  padding: var(--wm-space-3);
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-brand-surface);
  color: var(--wm-color-ink);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
}

.wm-signup__error-banner {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
  padding: var(--wm-space-3) var(--wm-space-4);
  border: 1px solid var(--wm-color-error);
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-error-surface);
}

.wm-signup__error-text {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-signup__fields {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-signup__region-group {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-signup__agreements {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  margin: 0;
  padding: var(--wm-space-3) var(--wm-space-4);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-soft);
}

.wm-signup__agreements-title {
  padding: 0 var(--wm-space-1);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-signup__agree-all {
  padding-bottom: var(--wm-space-2);
  border-bottom: 1px solid var(--wm-color-line);
}

.wm-signup__agree-items {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-signup__submit {
  padding-top: var(--wm-space-2);
}
</style>
