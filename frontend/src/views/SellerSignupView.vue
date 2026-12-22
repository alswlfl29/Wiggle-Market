<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import logoSvg from '../assets/Logo.svg';
import { UiButton, UiCheckbox, UiStateView, UiTextField } from '../components/ui';
import { signupSeller } from '../features/auth/api/authApi';
import RegionSearchSheet from '../features/auth/components/RegionSearchSheet.vue';
import {
  clearSignupContext,
  setAuthenticatedMember,
  useAuthSession,
} from '../features/auth/composables/useAuthSession';
import type { SelectedAddress, SellerSelfProfile } from '../features/auth/types';
import { loadKakaoPostcodeScript } from '../features/auth/utils/addressSearch';
import {
  isValidEmail,
  isValidKoreanPhone,
  normalizePhoneNumber,
  resolveReturnToForRole,
} from '../features/auth/utils/returnTo';
import { isApiError } from '../types/apiError';

type SellerSignupStep = 1 | 2 | 3 | 4;

const STEP_LABELS: readonly { step: SellerSignupStep; label: string }[] = [
  { step: 1, label: '판매자 정보' },
  { step: 2, label: '스토어 정보' },
  { step: 3, label: '가입정보 확인' },
  { step: 4, label: '가입 완료' },
];

const router = useRouter();
const { signupContext } = useAuthSession();

const currentStep = ref<SellerSignupStep>(1);
const completedSeller = ref<SellerSelfProfile | null>(null);
const completedReturnTo = ref('/seller');

const hasValidContext = computed(
  () =>
    completedSeller.value !== null ||
    (signupContext.value !== null && signupContext.value.flow === 'SELLER'),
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
  legalName: '',
  birthDate: '',
  detailAddress: '',
  displayName: '',
  storeUrl: '',
  introduction: '',
  customerPhone: '',
  termsAgreed: false,
  privacyAgreed: false,
});

const selectedAddress = ref<SelectedAddress | null>(null);
const addressSheetOpen = ref(false);
const submitting = ref(false);

onMounted(() => {
  void loadKakaoPostcodeScript().catch(() => {});
});

const bannerError = ref<{
  code: string;
  message: string;
  requiresReauth: boolean;
} | null>(null);

const fieldErrors = reactive({
  name: '',
  email: '',
  phone: '',
  legalName: '',
  birthDate: '',
  address: '',
  detailAddress: '',
  displayName: '',
  storeUrl: '',
  introduction: '',
  customerPhone: '',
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

const addressDisplayValue = computed(() => {
  if (!selectedAddress.value) {
    return '';
  }
  const { postalCode, roadAddress } = selectedAddress.value;
  return postalCode ? `[${postalCode}] ${roadAddress}` : roadAddress;
});

watch(
  signupContext,
  (ctx) => {
    if (!ctx || ctx.flow !== 'SELLER') {
      return;
    }
    if (!form.name && ctx.basic.name) {
      form.name = ctx.basic.name;
    }
    if (!form.legalName && ctx.basic.name) {
      form.legalName = ctx.basic.name;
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

function normalizeBirthDateInput(raw: string): string {
  return raw.trim().replace(/\./g, '-');
}

function isValidBirthDate(raw: string): boolean {
  const normalized = normalizeBirthDateInput(raw);
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(normalized);
  if (!match) {
    return false;
  }
  const year = Number(match[1]);
  const month = Number(match[2]);
  const day = Number(match[3]);
  if (year < 1900 || month < 1 || month > 12 || day < 1 || day > 31) {
    return false;
  }
  const date = new Date(Date.UTC(year, month - 1, day));
  if (
    date.getUTCFullYear() !== year ||
    date.getUTCMonth() !== month - 1 ||
    date.getUTCDate() !== day
  ) {
    return false;
  }
  const now = new Date();
  const todayUtc = Date.UTC(now.getFullYear(), now.getMonth(), now.getDate());
  return date.getTime() <= todayUtc;
}

function isValidHttpsUrl(raw: string): boolean {
  const trimmed = raw.trim();
  if (!trimmed.startsWith('https://') || trimmed.length > 2048) {
    return false;
  }
  try {
    const parsed = new URL(trimmed);
    return parsed.protocol === 'https:' && parsed.hostname.length > 0;
  } catch {
    return false;
  }
}

function clearStep1Errors() {
  fieldErrors.name = '';
  fieldErrors.email = '';
  fieldErrors.phone = '';
  fieldErrors.legalName = '';
  fieldErrors.birthDate = '';
  fieldErrors.address = '';
  fieldErrors.detailAddress = '';
}

function clearStep2Errors() {
  fieldErrors.displayName = '';
  fieldErrors.storeUrl = '';
  fieldErrors.introduction = '';
  fieldErrors.customerPhone = '';
}

function clearStep3Errors() {
  fieldErrors.termsAgreed = '';
  fieldErrors.privacyAgreed = '';
}

function validateStep1(): boolean {
  clearStep1Errors();
  let valid = true;

  if (!form.name.trim()) {
    fieldErrors.name = '이름을 입력해 주세요.';
    valid = false;
  } else if ([...form.name.trim()].length > 100) {
    fieldErrors.name = '이름은 100자 이하로 입력해 주세요.';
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

  const trimmedLegalName = form.legalName.trim();
  if (!trimmedLegalName) {
    fieldErrors.legalName = '판매자 실명을 입력해 주세요.';
    valid = false;
  } else if ([...trimmedLegalName].length > 100) {
    fieldErrors.legalName = '판매자 실명은 100자 이하로 입력해 주세요.';
    valid = false;
  }

  if (form.birthDate.trim() && !isValidBirthDate(form.birthDate)) {
    fieldErrors.birthDate = '생년월일은 YYYY-MM-DD 형식의 유효한 날짜로 입력해 주세요.';
    valid = false;
  }

  if (
    !selectedAddress.value ||
    !/^\d{5}$/.test(selectedAddress.value.postalCode) ||
    !selectedAddress.value.roadAddress.trim()
  ) {
    fieldErrors.address = '도로명 주소를 검색해 선택해 주세요.';
    valid = false;
  }

  if (form.detailAddress.trim() && [...form.detailAddress.trim()].length > 200) {
    fieldErrors.detailAddress = '상세 주소는 200자 이하로 입력해 주세요.';
    valid = false;
  }

  return valid;
}

function validateStep2(): boolean {
  clearStep2Errors();
  let valid = true;

  const trimmedDisplayName = form.displayName.trim();
  if (!trimmedDisplayName) {
    fieldErrors.displayName = '스토어 이름을 입력해 주세요.';
    valid = false;
  } else if ([...trimmedDisplayName].length < 2 || [...trimmedDisplayName].length > 100) {
    fieldErrors.displayName = '스토어 이름은 2~100자로 입력해 주세요.';
    valid = false;
  }

  if (form.storeUrl.trim() && !isValidHttpsUrl(form.storeUrl)) {
    fieldErrors.storeUrl = '스토어 URL은 https:// 형식의 올바른 주소여야 합니다.';
    valid = false;
  }

  const trimmedIntro = form.introduction.trim();
  if (!trimmedIntro) {
    fieldErrors.introduction = '스토어 소개글을 입력해 주세요.';
    valid = false;
  } else if ([...trimmedIntro].length > 50) {
    fieldErrors.introduction = '소개글은 50자 이하로 입력해 주세요.';
    valid = false;
  }

  if (!form.customerPhone.trim()) {
    fieldErrors.customerPhone = '고객센터 전화번호를 입력해 주세요.';
    valid = false;
  } else if (!isValidKoreanPhone(form.customerPhone)) {
    fieldErrors.customerPhone = '고객센터 전화번호는 숫자 9~11자리로 입력해 주세요.';
    valid = false;
  }

  return valid;
}

function validateStep3(): boolean {
  clearStep3Errors();
  let valid = true;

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
): SellerSignupStep | null {
  let earliestStep: SellerSignupStep | null = null;

  const recordStep = (step: SellerSignupStep) => {
    if (earliestStep === null || step < earliestStep) {
      earliestStep = step;
    }
  };

  for (const item of fields) {
    const key = item.field.trim();
    if (key === 'basic.name' || key === 'name') {
      fieldErrors.name = item.message;
      recordStep(1);
    } else if (key === 'basic.email' || key === 'email') {
      fieldErrors.email = item.message;
      recordStep(1);
    } else if (key === 'basic.phone' || key === 'phone') {
      fieldErrors.phone = item.message;
      recordStep(1);
    } else if (key === 'seller.legal_name') {
      fieldErrors.legalName = item.message;
      recordStep(1);
    } else if (key === 'seller.birth_date') {
      fieldErrors.birthDate = item.message;
      recordStep(1);
    } else if (
      key === 'seller.postal_code' ||
      key === 'seller.road_address' ||
      key === 'seller.region_code' ||
      key === 'seller.region_level'
    ) {
      fieldErrors.address = item.message;
      recordStep(1);
    } else if (key === 'seller.detail_address') {
      fieldErrors.detailAddress = item.message;
      recordStep(1);
    } else if (key === 'seller.display_name') {
      fieldErrors.displayName = item.message;
      recordStep(2);
    } else if (key === 'seller.store_url') {
      fieldErrors.storeUrl = item.message;
      recordStep(2);
    } else if (key === 'seller.introduction') {
      fieldErrors.introduction = item.message;
      recordStep(2);
    } else if (key === 'seller.customer_phone') {
      fieldErrors.customerPhone = item.message;
      recordStep(2);
    } else if (key === 'terms_agreed') {
      fieldErrors.termsAgreed = item.message;
      recordStep(3);
    } else if (key === 'privacy_agreed') {
      fieldErrors.privacyAgreed = item.message;
      recordStep(3);
    }
  }

  return earliestStep;
}

function handleNextFromStep1() {
  bannerError.value = null;
  if (!validateStep1()) {
    return;
  }
  currentStep.value = 2;
}

function handleNextFromStep2() {
  bannerError.value = null;
  if (!validateStep2()) {
    return;
  }
  currentStep.value = 3;
}

function handleGoToStep(step: 1 | 2 | 3) {
  bannerError.value = null;
  currentStep.value = step;
}

function handleOpenAddressSearch() {
  addressSheetOpen.value = true;
}

function handleSelectAddress(address: SelectedAddress) {
  selectedAddress.value = address;
  fieldErrors.address = '';
  if (
    bannerError.value?.code === 'INVALID_INPUT' ||
    bannerError.value?.code === 'REGION_MAPPING_FAILED'
  ) {
    bannerError.value = null;
  }
}

async function handleSubmit() {
  if (submitting.value || !signupContext.value || signupContext.value.flow !== 'SELLER') {
    return;
  }

  bannerError.value = null;

  if (!validateStep1()) {
    currentStep.value = 1;
    return;
  }
  if (!validateStep2()) {
    currentStep.value = 2;
    return;
  }
  if (!validateStep3() || !selectedAddress.value) {
    return;
  }

  submitting.value = true;
  const currentContext = signupContext.value;

  try {
    const normalizedBirthDate = form.birthDate.trim()
      ? normalizeBirthDateInput(form.birthDate)
      : null;

    const response = await signupSeller({
      basic: {
        name: form.name.trim(),
        email: form.email.trim(),
        phone: normalizePhoneNumber(form.phone),
        ...(currentContext.basic.profile_image_url
          ? { profile_image_url: currentContext.basic.profile_image_url }
          : {}),
      },
      seller: {
        legal_name: form.legalName.trim(),
        birth_date: normalizedBirthDate,
        display_name: form.displayName.trim(),
        store_url: form.storeUrl.trim() || null,
        introduction: form.introduction.trim(),
        customer_phone: normalizePhoneNumber(form.customerPhone),
        postal_code: selectedAddress.value.postalCode,
        road_address: selectedAddress.value.roadAddress,
        detail_address: form.detailAddress.trim() || null,
        region_code: selectedAddress.value.regionCode,
        region_level: selectedAddress.value.regionLevel,
      },
      terms_agreed: form.termsAgreed,
      privacy_agreed: form.privacyAgreed,
    });

    completedSeller.value = response.seller;
    completedReturnTo.value = resolveReturnToForRole(
      response.member.role,
      response.return_to || currentContext.returnTo,
    );
    clearSignupContext();
    setAuthenticatedMember(response.member);
    currentStep.value = 4;
  } catch (error) {
    if (isApiError(error)) {
      const errorStep = applyApiFieldErrors(error.fields);

      if (error.code === 'SIGNUP_TICKET_EXPIRED') {
        bannerError.value = {
          code: error.code,
          message:
            '가입 유효시간이 만료되었어요. 입력하신 내용은 그대로 유지되며, 다시 네이버 인증을 진행해 주세요.',
          requiresReauth: true,
        };
      } else if (error.code === 'REGION_MAPPING_FAILED') {
        if (!fieldErrors.address) {
          fieldErrors.address = error.message || '선택한 주소의 지역을 확인할 수 없어요.';
        }
        bannerError.value = {
          code: error.code,
          message:
            error.message ||
            '선택한 주소의 지역을 확인할 수 없어요. 도로명 주소를 다시 선택해 주세요.',
          requiresReauth: false,
        };
        currentStep.value = 1;
      } else if (error.code === 'DUPLICATE_ACCOUNT') {
        bannerError.value = {
          code: error.code,
          message: error.message || '이미 가입된 계정 정보가 있어요. 입력 내용을 확인해 주세요.',
          requiresReauth: error.action === 'LOGIN',
        };
        if (errorStep !== null) {
          currentStep.value = errorStep;
        }
      } else if (error.code === 'INVALID_INPUT') {
        bannerError.value = {
          code: error.code,
          message: error.message || '입력하신 항목을 다시 확인해 주세요.',
          requiresReauth: false,
        };
        if (errorStep !== null) {
          currentStep.value = errorStep;
        }
      } else {
        bannerError.value = {
          code: error.code,
          message: error.message || '업체 가입을 완료하지 못했어요. 잠시 후 다시 시도해 주세요.',
          requiresReauth: false,
        };
      }
    } else {
      bannerError.value = {
        code: 'UNKNOWN_ERROR',
        message: '업체 가입을 완료하지 못했어요. 네트워크 상태를 확인한 뒤 다시 시도해 주세요.',
        requiresReauth: false,
      };
    }
  } finally {
    submitting.value = false;
  }
}

function handleRestartSellerLogin() {
  const returnTo = signupContext.value?.returnTo;
  clearSignupContext();
  void router.replace({
    path: '/seller/login',
    query: returnTo && returnTo !== '/' ? { redirect: returnTo } : undefined,
  });
}

function handleGoSellerHome() {
  void router.replace(completedReturnTo.value);
}

function handleGoFirstProductCreate() {
  void router.replace('/seller/products/new');
}
</script>

<template>
  <section class="wm-seller-signup" aria-labelledby="seller-signup-heading">
    <UiStateView
      v-if="!hasValidContext"
      state="empty"
      title="업체 가입 인증 정보가 없어요"
      description="보안을 위해 새로고침 후에는 네이버 업체 로그인부터 다시 진행해 주세요."
      action-label="판매업체 로그인으로 이동"
      data-testid="seller-signup-no-context"
      @action="handleRestartSellerLogin"
    />

    <div v-else class="wm-seller-signup__container">
      <ol class="wm-seller-signup__steps" aria-label="업체 가입 단계">
        <li
          v-for="item in STEP_LABELS"
          :key="item.step"
          class="wm-seller-signup__step-chip"
          :class="{
            'wm-seller-signup__step-chip--active': currentStep === item.step,
            'wm-seller-signup__step-chip--done': currentStep > item.step,
          }"
          :aria-current="currentStep === item.step ? 'step' : undefined"
          :data-testid="`seller-step-chip-${item.step}`"
        >
          {{ item.label }}
        </li>
      </ol>

      <div
        v-if="bannerError"
        class="wm-seller-signup__error-banner"
        role="alert"
        data-testid="seller-signup-error-banner"
      >
        <p class="wm-seller-signup__error-text">{{ bannerError.message }}</p>
        <UiButton
          v-if="bannerError.requiresReauth"
          tone="neutral"
          variant="outlined"
          size="small"
          data-testid="seller-signup-reauth-button"
          @click="handleRestartSellerLogin"
        >
          네이버로 다시 인증하기
        </UiButton>
      </div>

      <!-- Step 1: 판매자 정보 -->
      <form
        v-if="currentStep === 1"
        class="wm-seller-signup__form"
        novalidate
        data-testid="seller-signup-step-1"
        @submit.prevent="handleNextFromStep1"
      >
        <div class="wm-seller-signup__header">
          <h1 id="seller-signup-heading" class="wm-seller-signup__title">
            판매자 정보를 입력해 주세요
          </h1>
          <p class="wm-seller-signup__subtitle">구매자에게 안내되는 정보를 정확히 입력해 주세요.</p>
        </div>

        <p
          v-if="hasMissingBasicInfo"
          class="wm-seller-signup__notice"
          data-testid="seller-signup-missing-basic-notice"
        >
          네이버에서 제공되지 않은 기본정보는 직접 입력해 주세요.
        </p>

        <div class="wm-seller-signup__fields">
          <UiTextField
            v-model="form.name"
            name="name"
            label="계정 이름"
            placeholder="이름을 입력해 주세요"
            :required="isNameEditable"
            :disabled="!isNameEditable"
            :error="fieldErrors.name"
            autocomplete="name"
            data-testid="seller-basic-name-field"
            @update:model-value="fieldErrors.name = ''"
          />

          <UiTextField
            v-model="form.legalName"
            name="legal_name"
            label="판매자명(실명)"
            placeholder="홍길동"
            required
            :maxlength="100"
            :error="fieldErrors.legalName"
            data-testid="seller-legal-name-field"
            @update:model-value="fieldErrors.legalName = ''"
          />

          <UiTextField
            v-model="form.birthDate"
            name="birth_date"
            label="대표자 생년월일 (선택)"
            placeholder="YYYY-MM-DD"
            :error="fieldErrors.birthDate"
            inputmode="numeric"
            data-testid="seller-birth-date-field"
            @update:model-value="fieldErrors.birthDate = ''"
          />

          <UiTextField
            v-model="form.phone"
            name="phone"
            type="tel"
            label="연락처"
            placeholder="010-0000-0000"
            :required="isPhoneEditable"
            :disabled="!isPhoneEditable"
            :error="fieldErrors.phone"
            autocomplete="tel"
            inputmode="tel"
            data-testid="seller-basic-phone-field"
            @update:model-value="fieldErrors.phone = ''"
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
            data-testid="seller-basic-email-field"
            @update:model-value="fieldErrors.email = ''"
          />

          <div class="wm-seller-signup__address-group">
            <UiButton
              tone="neutral"
              variant="solid"
              size="large"
              block
              data-testid="seller-address-search-button"
              @click="handleOpenAddressSearch"
            >
              도로명 주소 검색
            </UiButton>

            <UiTextField
              :model-value="addressDisplayValue"
              name="road_address"
              label="판매자 주소"
              placeholder="도로명 주소를 검색해 주세요"
              required
              readonly
              :error="fieldErrors.address"
              data-testid="seller-address-field"
            />

            <UiTextField
              v-model="form.detailAddress"
              name="detail_address"
              label="상세 주소 (선택)"
              placeholder="동·호수 등 상세 주소를 입력해 주세요"
              :maxlength="200"
              :error="fieldErrors.detailAddress"
              data-testid="seller-detail-address-field"
              @update:model-value="fieldErrors.detailAddress = ''"
            />
          </div>
        </div>

        <div class="wm-seller-signup__actions">
          <UiButton
            type="submit"
            tone="brand"
            variant="solid"
            size="large"
            block
            data-testid="seller-step1-next-button"
          >
            다음
          </UiButton>
        </div>
      </form>

      <!-- Step 2: 스토어 정보 -->
      <form
        v-else-if="currentStep === 2"
        class="wm-seller-signup__form"
        novalidate
        data-testid="seller-signup-step-2"
        @submit.prevent="handleNextFromStep2"
      >
        <div class="wm-seller-signup__header">
          <h1 id="seller-signup-heading" class="wm-seller-signup__title">
            스토어 정보를 입력해 주세요
          </h1>
          <p class="wm-seller-signup__subtitle">구매자에게 안내되는 정보를 정확히 입력해 주세요.</p>
        </div>

        <div class="wm-seller-signup__fields">
          <UiTextField
            v-model="form.displayName"
            name="display_name"
            label="스토어 이름"
            placeholder="봄봄키즈"
            required
            :maxlength="100"
            :error="fieldErrors.displayName"
            data-testid="seller-display-name-field"
            @update:model-value="fieldErrors.displayName = ''"
          />

          <UiTextField
            v-model="form.storeUrl"
            name="store_url"
            type="url"
            label="스토어 URL (선택)"
            placeholder="https://"
            :error="fieldErrors.storeUrl"
            inputmode="url"
            data-testid="seller-store-url-field"
            @update:model-value="fieldErrors.storeUrl = ''"
          />

          <UiTextField
            v-model="form.introduction"
            name="introduction"
            label="소개글"
            placeholder="우리 가게를 소개해 주세요 (최대 50자)"
            required
            :maxlength="50"
            :error="fieldErrors.introduction"
            data-testid="seller-introduction-field"
            @update:model-value="fieldErrors.introduction = ''"
          />

          <UiTextField
            v-model="form.customerPhone"
            name="customer_phone"
            type="tel"
            label="고객센터 전화번호"
            placeholder="02-0000-0000"
            required
            inputmode="tel"
            :error="fieldErrors.customerPhone"
            data-testid="seller-customer-phone-field"
            @update:model-value="fieldErrors.customerPhone = ''"
          />

          <div class="wm-seller-signup__guide-box">
            <p class="wm-seller-signup__guide-title">고객센터 연락처 안내</p>
            <p class="wm-seller-signup__guide-desc">
              구매자에게 공개되는 번호예요. 개인 연락처와 구분해 입력해 주세요.
            </p>
          </div>
        </div>

        <div class="wm-seller-signup__actions wm-seller-signup__actions--split">
          <UiButton
            tone="neutral"
            variant="outlined"
            size="large"
            data-testid="seller-step2-prev-button"
            @click="handleGoToStep(1)"
          >
            이전
          </UiButton>
          <UiButton
            type="submit"
            tone="brand"
            variant="solid"
            size="large"
            block
            data-testid="seller-step2-next-button"
          >
            다음
          </UiButton>
        </div>
      </form>

      <!-- Step 3: 가입정보 확인 + 필수 약관 동의 -->
      <form
        v-else-if="currentStep === 3"
        class="wm-seller-signup__form"
        novalidate
        data-testid="seller-signup-step-3"
        @submit.prevent="handleSubmit"
      >
        <div class="wm-seller-signup__header">
          <h1 id="seller-signup-heading" class="wm-seller-signup__title">
            가입정보를 확인해 주세요
          </h1>
          <p class="wm-seller-signup__subtitle">
            제출 전 입력한 정보를 확인하고 필수 약관에 동의해 주세요.
          </p>
        </div>

        <div class="wm-seller-signup__summary-card" data-testid="seller-summary-seller">
          <div class="wm-seller-signup__summary-head">
            <h2 class="wm-seller-signup__summary-title">판매자 정보</h2>
            <UiButton
              tone="neutral"
              variant="text"
              size="small"
              data-testid="seller-edit-step1-button"
              @click="handleGoToStep(1)"
            >
              수정
            </UiButton>
          </div>
          <dl class="wm-seller-signup__summary-list">
            <div class="wm-seller-signup__summary-row">
              <dt>판매자명</dt>
              <dd>{{ form.legalName.trim() }}</dd>
            </div>
            <div v-if="form.birthDate.trim()" class="wm-seller-signup__summary-row">
              <dt>생년월일</dt>
              <dd>{{ normalizeBirthDateInput(form.birthDate) }}</dd>
            </div>
            <div class="wm-seller-signup__summary-row">
              <dt>이메일</dt>
              <dd>{{ form.email.trim() }}</dd>
            </div>
            <div class="wm-seller-signup__summary-row">
              <dt>연락처</dt>
              <dd>{{ form.phone.trim() }}</dd>
            </div>
            <div class="wm-seller-signup__summary-row">
              <dt>주소</dt>
              <dd>
                {{ addressDisplayValue }}
                <template v-if="form.detailAddress.trim()">
                  {{ form.detailAddress.trim() }}
                </template>
              </dd>
            </div>
          </dl>
        </div>

        <div class="wm-seller-signup__summary-card" data-testid="seller-summary-store">
          <div class="wm-seller-signup__summary-head">
            <h2 class="wm-seller-signup__summary-title">스토어 정보</h2>
            <UiButton
              tone="neutral"
              variant="text"
              size="small"
              data-testid="seller-edit-step2-button"
              @click="handleGoToStep(2)"
            >
              수정
            </UiButton>
          </div>
          <dl class="wm-seller-signup__summary-list">
            <div class="wm-seller-signup__summary-row">
              <dt>스토어 이름</dt>
              <dd>{{ form.displayName.trim() }}</dd>
            </div>
            <div v-if="form.storeUrl.trim()" class="wm-seller-signup__summary-row">
              <dt>스토어 URL</dt>
              <dd>{{ form.storeUrl.trim() }}</dd>
            </div>
            <div class="wm-seller-signup__summary-row">
              <dt>소개글</dt>
              <dd>{{ form.introduction.trim() }}</dd>
            </div>
            <div class="wm-seller-signup__summary-row">
              <dt>고객센터</dt>
              <dd>{{ form.customerPhone.trim() }}</dd>
            </div>
          </dl>
        </div>

        <fieldset class="wm-seller-signup__agreements">
          <legend class="wm-seller-signup__agreements-title">필수 약관 동의</legend>

          <div class="wm-seller-signup__agree-all">
            <UiCheckbox
              v-model="allAgreed"
              name="agree_all"
              label="필수 약관에 모두 동의합니다"
              data-testid="seller-agree-all"
            />
          </div>

          <div class="wm-seller-signup__agree-items">
            <UiCheckbox
              v-model="form.termsAgreed"
              name="terms_agreed"
              label="[필수] 꼬물장터 이용약관 동의"
              required
              :error="fieldErrors.termsAgreed"
              data-testid="seller-terms-checkbox"
              @update:model-value="fieldErrors.termsAgreed = ''"
            />

            <UiCheckbox
              v-model="form.privacyAgreed"
              name="privacy_agreed"
              label="[필수] 개인정보 수집 및 이용 동의"
              required
              :error="fieldErrors.privacyAgreed"
              data-testid="seller-privacy-checkbox"
              @update:model-value="fieldErrors.privacyAgreed = ''"
            />
          </div>
        </fieldset>

        <div class="wm-seller-signup__actions wm-seller-signup__actions--split">
          <UiButton
            tone="neutral"
            variant="outlined"
            size="large"
            :disabled="submitting"
            data-testid="seller-step3-prev-button"
            @click="handleGoToStep(2)"
          >
            이전
          </UiButton>
          <UiButton
            type="submit"
            tone="brand"
            variant="solid"
            size="large"
            block
            :loading="submitting"
            data-testid="seller-submit-button"
          >
            업체 가입 완료하기
          </UiButton>
        </div>
      </form>

      <!-- Step 4: 업체 가입 완료 -->
      <div
        v-else-if="currentStep === 4 && completedSeller"
        class="wm-seller-signup__complete"
        data-testid="seller-signup-complete"
      >
        <div class="wm-seller-signup__header">
          <h1 id="seller-signup-heading" class="wm-seller-signup__title">
            첫 판매를 시작해 볼까요?
          </h1>
          <p class="wm-seller-signup__subtitle">
            {{ completedSeller.display_name }}의 꼬물장터 가입이 완료됐어요.
          </p>
        </div>

        <div class="wm-seller-signup__complete-card">
          <div class="wm-seller-signup__complete-brand">
            <img :src="logoSvg" alt="꼬물장터" class="wm-seller-signup__complete-brand-logo" />
          </div>
          <p class="wm-seller-signup__complete-store" data-testid="seller-complete-display-name">
            {{ completedSeller.display_name }}
          </p>
          <p class="wm-seller-signup__complete-desc">
            첫 상품을 등록하고 새로운 가족들을 만나 보세요.
          </p>
        </div>

        <div class="wm-seller-signup__complete-actions">
          <UiButton
            tone="neutral"
            variant="text"
            size="medium"
            block
            data-testid="seller-complete-home-button"
            @click="handleGoSellerHome"
          >
            업체 관리로 이동
          </UiButton>
          <UiButton
            tone="brand"
            variant="solid"
            size="large"
            block
            data-testid="seller-complete-register-button"
            @click="handleGoFirstProductCreate"
          >
            첫 상품 등록하기
          </UiButton>
        </div>
      </div>
    </div>

    <RegionSearchSheet
      v-model:open="addressSheetOpen"
      sheet-title="판매자 주소 검색"
      require-postal-code
      @select-address="handleSelectAddress"
    />
  </section>
</template>

<style scoped>
.wm-seller-signup {
  display: flex;
  flex-direction: column;
  padding-bottom: var(--wm-space-6);
}

.wm-seller-signup__container {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}

.wm-seller-signup__steps {
  display: flex;
  flex-wrap: wrap;
  gap: var(--wm-space-2);
  margin: 0;
  padding: 0;
  list-style: none;
}

.wm-seller-signup__step-chip {
  padding: 6px 10px;
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-gray);
  color: var(--wm-color-sub);
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  font-weight: 600;
}

.wm-seller-signup__step-chip--active {
  background-color: var(--wm-color-brand-primary);
  color: var(--wm-color-on-brand);
}

.wm-seller-signup__step-chip--done {
  background-color: var(--wm-color-brand-surface);
  color: var(--wm-color-ink);
}

.wm-seller-signup__form {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}

.wm-seller-signup__header {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-seller-signup__title {
  margin: 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-seller-signup__subtitle {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-seller-signup__notice {
  margin: 0;
  padding: var(--wm-space-3);
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-brand-surface);
  color: var(--wm-color-ink);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
}

.wm-seller-signup__error-banner {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
  padding: var(--wm-space-3) var(--wm-space-4);
  border: 1px solid var(--wm-color-error);
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-error-surface);
}

.wm-seller-signup__error-text {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-seller-signup__fields {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-seller-signup__address-group {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-seller-signup__guide-box {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-soft);
}

.wm-seller-signup__guide-title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-seller-signup__guide-desc {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-seller-signup__summary-card {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
  padding: var(--wm-space-4);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-white);
}

.wm-seller-signup__summary-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-seller-signup__summary-title {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-seller-signup__summary-list {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  margin: 0;
}

.wm-seller-signup__summary-row {
  display: flex;
  gap: var(--wm-space-3);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
}

.wm-seller-signup__summary-row dt {
  width: 76px;
  flex-shrink: 0;
  color: var(--wm-color-sub);
}

.wm-seller-signup__summary-row dd {
  margin: 0;
  color: var(--wm-color-ink);
  word-break: break-word;
}

.wm-seller-signup__agreements {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  margin: 0;
  padding: var(--wm-space-3) var(--wm-space-4);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-soft);
}

.wm-seller-signup__agreements-title {
  padding: 0 var(--wm-space-1);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-seller-signup__agree-all {
  padding-bottom: var(--wm-space-2);
  border-bottom: 1px solid var(--wm-color-line);
}

.wm-seller-signup__agree-items {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-seller-signup__actions {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  padding-top: var(--wm-space-2);
}

.wm-seller-signup__actions--split {
  flex-direction: row;
  align-items: center;
  gap: var(--wm-space-3);
}

.wm-seller-signup__complete {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}

.wm-seller-signup__complete-card {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  padding: var(--wm-space-5) var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-soft);
}

.wm-seller-signup__complete-brand {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  margin: 0;
}

.wm-seller-signup__complete-brand-logo {
  display: block;
  height: 32px;
  width: auto;
}

.wm-seller-signup__complete-store {
  margin: var(--wm-space-1) 0 0;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-seller-signup__complete-desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-seller-signup__complete-actions {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}
</style>
