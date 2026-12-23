<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  UiBadge,
  UiButton,
  UiDialog,
  UiStateView,
  UiTextArea,
  UiTextField,
  UiToast,
} from '../components/ui';
import { fetchMyProfile, logoutAuth } from '../features/auth/api/authApi';
import RegionSearchSheet from '../features/auth/components/RegionSearchSheet.vue';
import {
  setAuthenticatedMember,
  useAuthSession,
} from '../features/auth/composables/useAuthSession';
import type { SelectedAddress } from '../features/auth/types';
import { loadKakaoPostcodeScript } from '../features/auth/utils/addressSearch';
import {
  fetchMySellerProfile,
  updateMySellerProfile,
} from '../features/seller/api/sellerProfileApi';
import type { SellerSelfProfile } from '../features/seller/types';
import {
  buildSellerProfilePatchPayload,
  createEmptySellerProfileFieldErrors,
  createSellerProfileDraft,
  formatSellerDateTime,
  hasFieldErrors,
  hasSellerProfileChanges,
  mapSellerProfileApiFieldErrors,
  sellerProfileLoadError,
  validateSellerProfileDraft,
  type SellerProfileFieldErrors,
  type SellerProfileFormDraft,
  type SellerProfileLoadErrorState,
} from '../features/seller/utils/sellerProfileForm';
import { useUnsavedChangesGuard } from '../lib/navigation';
import { isApiError } from '../types/apiError';

const route = useRoute();
const router = useRouter();
const { currentMember, clearAuthSession } = useAuthSession();

const profile = ref<SellerSelfProfile | null>(null);
const loading = ref(true);
const loadError = ref<SellerProfileLoadErrorState | null>(null);
const saving = ref(false);
const addressSheetOpen = ref(false);
const logoutDialogOpen = ref(false);
const loggingOut = ref(false);

const bannerMessage = ref<{ tone: 'error' | 'info'; text: string } | null>(null);
const toast = reactive({
  open: false,
  message: '',
  variant: 'normal' as 'normal' | 'positive' | 'cautionary' | 'negative',
});

const draft = reactive<SellerProfileFormDraft>({
  displayName: '',
  introduction: '',
  customerPhone: '',
  storeUrl: '',
  legalName: '',
  birthDateAction: 'keep',
  birthDateInput: '',
  selectedAddress: null,
  detailAddress: '',
});

const fieldErrors = reactive<SellerProfileFieldErrors>(createEmptySellerProfileFieldErrors());

let activeController: AbortController | null = null;

function clearAllFieldErrors() {
  Object.assign(fieldErrors, createEmptySellerProfileFieldErrors());
}

function applyProfileToDraft(nextProfile: SellerSelfProfile) {
  profile.value = nextProfile;
  Object.assign(draft, createSellerProfileDraft(nextProfile));
  clearAllFieldErrors();
}

const addressDisplayValue = computed(() => {
  if (draft.selectedAddress) {
    const { postalCode, roadAddress } = draft.selectedAddress;
    return postalCode ? `[${postalCode}] ${roadAddress}` : roadAddress;
  }
  if (!profile.value) {
    return '';
  }
  const { postal_code: postalCode, road_address: roadAddress } = profile.value;
  return postalCode ? `[${postalCode}] ${roadAddress}` : roadAddress;
});

const hasChanges = computed(() => {
  if (!profile.value) {
    return false;
  }
  return hasSellerProfileChanges(draft, profile.value);
});

useUnsavedChangesGuard(hasChanges, {
  shouldBypass: (to) => to.path === '/seller/login' || to.path === '/login',
});

const registeredAtLabel = computed(() =>
  profile.value ? formatSellerDateTime(profile.value.created_at) : '-',
);

const updatedAtLabel = computed(() =>
  profile.value ? formatSellerDateTime(profile.value.updated_at) : '-',
);

async function loadProfile() {
  activeController?.abort();
  const controller = new AbortController();
  activeController = controller;

  loading.value = true;
  loadError.value = null;
  bannerMessage.value = null;

  try {
    const data = await fetchMySellerProfile(controller.signal);
    if (controller.signal.aborted) {
      return;
    }
    applyProfileToDraft(data);
  } catch (cause) {
    if (controller.signal.aborted) {
      return;
    }
    profile.value = null;
    loadError.value = sellerProfileLoadError(cause);
  } finally {
    if (activeController === controller) {
      loading.value = false;
      activeController = null;
    }
  }
}

function handleLoadErrorAction() {
  if (loadError.value?.status === 401) {
    void router.push({ path: '/seller/login', query: { redirect: route.fullPath } });
    return;
  }
  if (loadError.value?.status === 403 || loadError.value?.status === 404) {
    void router.push('/');
    return;
  }
  void loadProfile();
}

function showToast(message: string, variant: 'normal' | 'positive' | 'cautionary' | 'negative') {
  toast.message = message;
  toast.variant = variant;
  toast.open = true;
}

function handleStartBirthDateEdit() {
  draft.birthDateAction = 'edit';
  draft.birthDateInput = '';
  fieldErrors.birthDate = '';
  bannerMessage.value = null;
}

function handleStartBirthDateClear() {
  draft.birthDateAction = 'clear';
  draft.birthDateInput = '';
  fieldErrors.birthDate = '';
  bannerMessage.value = null;
}

function handleCancelBirthDateChange() {
  draft.birthDateAction = 'keep';
  draft.birthDateInput = '';
  fieldErrors.birthDate = '';
  bannerMessage.value = null;
}

function handleOpenAddressSearch() {
  addressSheetOpen.value = true;
}

function handleSelectAddress(address: SelectedAddress) {
  draft.selectedAddress = address;
  fieldErrors.address = '';
  bannerMessage.value = null;
}

function handleCancelAddressChange() {
  draft.selectedAddress = null;
  fieldErrors.address = '';
  bannerMessage.value = null;
}

function handleResetDraft() {
  if (!profile.value || saving.value) {
    return;
  }
  applyProfileToDraft(profile.value);
  bannerMessage.value = null;
}

function openLogoutDialog() {
  if (loggingOut.value) {
    return;
  }
  logoutDialogOpen.value = true;
}

async function confirmLogout() {
  if (loggingOut.value) {
    return;
  }
  loggingOut.value = true;
  try {
    await logoutAuth();
    clearAuthSession({ broadcast: true });
    logoutDialogOpen.value = false;
    await router.replace('/seller/login');
  } catch {
    logoutDialogOpen.value = false;
    showToast('로그아웃 처리에 실패했어요. 잠시 후 다시 시도해 주세요.', 'negative');
  } finally {
    loggingOut.value = false;
  }
}

async function handleSubmit() {
  if (saving.value || !profile.value) {
    return;
  }

  bannerMessage.value = null;
  clearAllFieldErrors();

  const validation = validateSellerProfileDraft(draft);
  if (hasFieldErrors(validation)) {
    Object.assign(fieldErrors, validation);
    bannerMessage.value = {
      tone: 'error',
      text: '입력하신 항목을 다시 확인해 주세요.',
    };
    return;
  }

  const payload = buildSellerProfilePatchPayload(draft, profile.value);
  if (Object.keys(payload).length === 0) {
    bannerMessage.value = {
      tone: 'info',
      text: '변경된 항목이 없어 기존 업체 정보를 그대로 유지했어요.',
    };
    showToast('변경된 내용이 없어 기존 정보를 유지했어요.', 'normal');
    return;
  }

  const addressChanged = Boolean(payload.postal_code || payload.road_address);
  saving.value = true;

  try {
    const updated = await updateMySellerProfile(payload);
    applyProfileToDraft(updated);
    showToast('업체 정보가 저장되었어요.', 'positive');

    if (addressChanged && currentMember.value) {
      try {
        const refreshedMember = await fetchMyProfile();
        setAuthenticatedMember(refreshedMember);
      } catch {
        // 활동지역 세션 동기화 실패는 저장 결과를 되돌리지 않는다.
      }
    }
  } catch (cause) {
    if (isApiError(cause)) {
      const mapped = mapSellerProfileApiFieldErrors(cause.fields);
      Object.assign(fieldErrors, mapped);

      if (cause.status === 401) {
        bannerMessage.value = {
          tone: 'error',
          text: '로그인이 만료되었어요. 입력하신 내용을 확인한 뒤 다시 로그인해 주세요.',
        };
      } else if (cause.status === 403) {
        bannerMessage.value = {
          tone: 'error',
          text: '판매업체 계정에서만 업체 정보를 수정할 수 있어요.',
        };
      } else if (cause.code === 'REGION_MAPPING_FAILED') {
        if (!fieldErrors.address) {
          fieldErrors.address =
            cause.message ||
            '선택한 주소의 활동지역을 확인할 수 없어요. 주소를 다시 선택해 주세요.';
        }
        bannerMessage.value = {
          tone: 'error',
          text:
            cause.message ||
            '선택한 주소의 활동지역을 확인할 수 없어요. 도로명 주소를 다시 선택해 주세요.',
        };
      } else if (cause.code === 'INVALID_INPUT') {
        bannerMessage.value = {
          tone: 'error',
          text: cause.message || '입력하신 항목을 다시 확인해 주세요.',
        };
      } else {
        bannerMessage.value = {
          tone: 'error',
          text: cause.message || '업체 정보를 저장하지 못했어요. 잠시 후 다시 시도해 주세요.',
        };
      }
    } else {
      bannerMessage.value = {
        tone: 'error',
        text: '업체 정보를 저장하지 못했어요. 네트워크 상태를 확인한 뒤 다시 시도해 주세요.',
      };
    }
  } finally {
    saving.value = false;
  }
}

watch(
  () => `${currentMember.value?.id ?? ''}:${currentMember.value?.role ?? ''}`,
  () => {
    if (!saving.value) {
      void loadProfile();
    }
  },
);

onMounted(() => {
  void loadKakaoPostcodeScript().catch(() => {});
  void loadProfile();
});

onBeforeUnmount(() => {
  activeController?.abort();
});
</script>

<template>
  <section class="wm-seller-profile" aria-labelledby="seller-profile-heading">
    <header class="wm-seller-profile__header">
      <h1 id="seller-profile-heading" class="wm-seller-profile__title">업체 정보 관리</h1>
      <p class="wm-seller-profile__subtitle">
        구매자에게 공개되는 스토어 정보와 비공개 판매자 등록 정보를 구분해 관리할 수 있어요.
      </p>
    </header>

    <UiStateView
      v-if="loading"
      state="loading"
      title="업체 정보를 불러오는 중"
      data-testid="seller-profile-loading"
    />

    <UiStateView
      v-else-if="loadError"
      :state="loadError.state"
      :title="loadError.title"
      :description="loadError.description"
      :action-label="loadError.actionLabel"
      data-testid="seller-profile-error"
      @action="handleLoadErrorAction"
    />

    <form
      v-else-if="profile"
      class="wm-seller-profile__form"
      novalidate
      data-testid="seller-profile-form"
      @submit.prevent="handleSubmit"
    >
      <!-- 등록 정보 및 판매 가능 상태 안내 -->
      <section
        class="wm-seller-profile__card wm-seller-profile__status"
        data-testid="seller-status-card"
      >
        <div class="wm-seller-profile__status-top">
          <h2 class="wm-seller-profile__section-title">업체 등록 상태</h2>
          <UiBadge label="판매 활동 가능" tone="positive" variant="soft" size="small" />
        </div>
        <p class="wm-seller-profile__status-desc">
          업체 등록 정보가 저장되어 있으며, 상품 등록과 판매 활동을 정상적으로 이용할 수 있어요.
          정보를 수정해도 판매 권한은 유지되며 변경한 항목만 저장됩니다.
        </p>
        <dl class="wm-seller-profile__meta">
          <div class="wm-seller-profile__meta-item">
            <dt>최초 등록</dt>
            <dd data-testid="seller-created-at">{{ registeredAtLabel }}</dd>
          </div>
          <div class="wm-seller-profile__meta-item">
            <dt>최근 수정</dt>
            <dd data-testid="seller-updated-at">{{ updatedAtLabel }}</dd>
          </div>
        </dl>
      </section>

      <div
        v-if="bannerMessage"
        class="wm-seller-profile__banner"
        :class="`wm-seller-profile__banner--${bannerMessage.tone}`"
        :role="bannerMessage.tone === 'error' ? 'alert' : 'status'"
        data-testid="seller-profile-banner"
      >
        {{ bannerMessage.text }}
      </div>

      <!-- 공개 스토어 정보 -->
      <section class="wm-seller-profile__card" data-testid="seller-public-section">
        <div class="wm-seller-profile__section-header">
          <div class="wm-seller-profile__section-title-row">
            <h2 class="wm-seller-profile__section-title">공개 스토어 정보</h2>
            <UiBadge label="구매자 공개" tone="brand" variant="soft" size="small" />
          </div>
          <p class="wm-seller-profile__section-desc">
            상품 상세 페이지와 스토어 안내 영역에서 구매자에게 표시되는 정보예요.
          </p>
        </div>

        <div class="wm-seller-profile__fields">
          <UiTextField
            v-model="draft.displayName"
            name="display_name"
            label="스토어 이름"
            placeholder="스토어 이름을 입력해 주세요"
            required
            :maxlength="100"
            :error="fieldErrors.displayName"
            data-testid="seller-display-name-field"
            @update:model-value="fieldErrors.displayName = ''"
          />

          <UiTextArea
            v-model="draft.introduction"
            name="introduction"
            label="스토어 소개"
            placeholder="스토어를 한 줄로 소개해 주세요 (최대 50자)"
            required
            :rows="3"
            :maxlength="50"
            show-count
            :error="fieldErrors.introduction"
            data-testid="seller-introduction-field"
            @update:model-value="fieldErrors.introduction = ''"
          />

          <UiTextField
            v-model="draft.customerPhone"
            name="customer_phone"
            type="tel"
            label="고객센터 연락처"
            placeholder="010-0000-0000 또는 02-0000-0000"
            required
            inputmode="tel"
            :error="fieldErrors.customerPhone"
            data-testid="seller-customer-phone-field"
            @update:model-value="fieldErrors.customerPhone = ''"
          />

          <UiTextField
            v-model="draft.storeUrl"
            name="store_url"
            type="url"
            label="스토어 URL (선택)"
            placeholder="https://example.com"
            hint="비워두고 저장하면 등록된 스토어 URL이 삭제돼요."
            inputmode="url"
            :error="fieldErrors.storeUrl"
            data-testid="seller-store-url-field"
            @update:model-value="fieldErrors.storeUrl = ''"
          />
        </div>
      </section>

      <!-- 비공개 판매자 정보 -->
      <section class="wm-seller-profile__card" data-testid="seller-private-section">
        <div class="wm-seller-profile__section-header">
          <div class="wm-seller-profile__section-title-row">
            <h2 class="wm-seller-profile__section-title">판매자 등록 정보</h2>
            <UiBadge label="비공개" tone="neutral" variant="soft" size="small" />
          </div>
          <p class="wm-seller-profile__section-desc">
            구매자에게 노출되지 않는 판매자 확인용 정보예요. 변경하지 않은 항목은 기존 값이
            유지돼요.
          </p>
        </div>

        <div class="wm-seller-profile__fields">
          <UiTextField
            v-model="draft.legalName"
            name="legal_name"
            label="판매자명(실명)"
            placeholder="실명을 입력해 주세요"
            required
            :maxlength="100"
            :error="fieldErrors.legalName"
            data-testid="seller-legal-name-field"
            @update:model-value="fieldErrors.legalName = ''"
          />

          <!-- 생년월일 마스킹 관리 -->
          <div class="wm-seller-profile__subsection" data-testid="seller-birth-date-section">
            <div class="wm-seller-profile__sublabel-row">
              <span class="wm-seller-profile__sublabel">대표자 생년월일 (선택)</span>
              <UiBadge
                v-if="draft.birthDateAction === 'edit'"
                label="변경 예정"
                tone="info"
                variant="soft"
                size="small"
              />
              <UiBadge
                v-else-if="draft.birthDateAction === 'clear'"
                label="삭제 예정"
                tone="warning"
                variant="soft"
                size="small"
              />
            </div>

            <div class="wm-seller-profile__masked-box">
              <span class="wm-seller-profile__masked-value" data-testid="seller-birth-date-masked">
                {{ profile.birth_date_masked ?? '미등록' }}
              </span>
              <span class="wm-seller-profile__masked-caption">
                보안을 위해 마스킹된 값만 표시되며, 변경하지 않으면 기존 값이 그대로 유지됩니다.
              </span>
            </div>

            <div v-if="draft.birthDateAction === 'keep'" class="wm-seller-profile__inline-actions">
              <UiButton
                tone="neutral"
                variant="outlined"
                size="small"
                data-testid="seller-birth-date-edit-button"
                @click="handleStartBirthDateEdit"
              >
                {{ profile.birth_date_masked ? '생년월일 변경' : '생년월일 등록' }}
              </UiButton>
              <UiButton
                v-if="profile.birth_date_masked"
                tone="neutral"
                variant="text"
                size="small"
                data-testid="seller-birth-date-clear-button"
                @click="handleStartBirthDateClear"
              >
                생년월일 삭제
              </UiButton>
            </div>

            <div v-else-if="draft.birthDateAction === 'edit'" class="wm-seller-profile__edit-box">
              <UiTextField
                v-model="draft.birthDateInput"
                name="birth_date"
                label="새 생년월일"
                placeholder="YYYY-MM-DD"
                hint="원문 날짜(예: 1990-05-01)를 직접 입력해 주세요. 마스킹(*) 값은 저장할 수 없어요."
                inputmode="numeric"
                :error="fieldErrors.birthDate"
                data-testid="seller-birth-date-input"
                @update:model-value="fieldErrors.birthDate = ''"
              />
              <div class="wm-seller-profile__inline-actions">
                <UiButton
                  tone="neutral"
                  variant="text"
                  size="small"
                  data-testid="seller-birth-date-cancel-button"
                  @click="handleCancelBirthDateChange"
                >
                  변경 취소
                </UiButton>
              </div>
            </div>

            <div
              v-else-if="draft.birthDateAction === 'clear'"
              class="wm-seller-profile__clear-notice"
              data-testid="seller-birth-date-clear-notice"
            >
              <p class="wm-seller-profile__clear-text">
                저장 시 등록된 생년월일 정보가 삭제됩니다.
              </p>
              <UiButton
                tone="neutral"
                variant="text"
                size="small"
                data-testid="seller-birth-date-cancel-clear-button"
                @click="handleCancelBirthDateChange"
              >
                삭제 취소
              </UiButton>
            </div>
          </div>

          <!-- 판매자 주소 -->
          <div class="wm-seller-profile__subsection" data-testid="seller-address-section">
            <div class="wm-seller-profile__sublabel-row">
              <span class="wm-seller-profile__sublabel">판매자 주소</span>
              <UiBadge
                v-if="draft.selectedAddress"
                label="변경 예정"
                tone="info"
                variant="soft"
                size="small"
                data-testid="seller-address-changed-badge"
              />
            </div>

            <div class="wm-seller-profile__inline-actions">
              <UiButton
                tone="neutral"
                variant="outlined"
                size="medium"
                data-testid="seller-address-search-button"
                @click="handleOpenAddressSearch"
              >
                도로명 주소 검색
              </UiButton>
              <UiButton
                v-if="draft.selectedAddress"
                tone="neutral"
                variant="text"
                size="small"
                data-testid="seller-address-cancel-button"
                @click="handleCancelAddressChange"
              >
                주소 변경 취소
              </UiButton>
            </div>

            <UiTextField
              :model-value="addressDisplayValue"
              name="road_address"
              label="우편번호 및 도로명 주소"
              readonly
              hint="주소를 변경하면 계정 활동지역도 새 주소 기준으로 함께 갱신됩니다."
              :error="fieldErrors.address"
              data-testid="seller-address-field"
            />

            <UiTextField
              v-model="draft.detailAddress"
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
      </section>

      <div class="wm-seller-profile__actions">
        <UiButton
          v-if="hasChanges"
          tone="neutral"
          variant="outlined"
          size="large"
          :disabled="saving"
          data-testid="seller-profile-reset-button"
          @click="handleResetDraft"
        >
          입력 되돌리기
        </UiButton>
        <UiButton
          type="submit"
          tone="brand"
          variant="solid"
          size="large"
          block
          :loading="saving"
          data-testid="seller-profile-submit-button"
        >
          변경 사항 저장
        </UiButton>
      </div>
      <div class="wm-seller-profile__footer">
        <UiButton
          variant="text"
          tone="neutral"
          size="medium"
          :loading="loggingOut"
          data-testid="seller-logout-button"
          @click="openLogoutDialog"
        >
          로그아웃
        </UiButton>
      </div>
    </form>

    <RegionSearchSheet
      v-model:open="addressSheetOpen"
      sheet-title="판매자 주소 검색"
      require-postal-code
      @select-address="handleSelectAddress"
    />

    <UiDialog
      v-model:open="logoutDialogOpen"
      title="로그아웃할까요?"
      description="현재 기기에서 로그아웃하고 판매업체 로그인 화면으로 이동합니다."
      variant="confirm"
      confirm-label="로그아웃"
      cancel-label="취소"
      confirm-tone="danger"
      :loading="loggingOut"
      @confirm="confirmLogout"
    />

    <UiToast v-model:open="toast.open" :message="toast.message" :variant="toast.variant" />
  </section>
</template>

<style scoped>
.wm-seller-profile {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
  padding-bottom: var(--wm-space-8);
}

.wm-seller-profile__tabs {
  display: flex;
  flex-wrap: wrap;
  gap: var(--wm-space-2);
}

.wm-seller-profile__header {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-seller-profile__title {
  margin: var(--wm-space-2) 0 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-seller-profile__subtitle {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-seller-profile__form {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-seller-profile__card {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
  padding: var(--wm-card-padding);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-white);
}

.wm-seller-profile__status {
  background-color: var(--wm-color-soft);
}

.wm-seller-profile__status-top,
.wm-seller-profile__section-title-row,
.wm-seller-profile__sublabel-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-seller-profile__section-header {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-seller-profile__section-title {
  margin: 0;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-seller-profile__status-desc,
.wm-seller-profile__section-desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-seller-profile__meta {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--wm-space-3);
  margin: 0;
  padding-top: var(--wm-space-3);
  border-top: 1px solid var(--wm-color-line);
}

.wm-seller-profile__meta-item {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.wm-seller-profile__meta-item dt {
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-muted);
}

.wm-seller-profile__meta-item dd {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-ink);
}

.wm-seller-profile__banner {
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-md);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
}

.wm-seller-profile__banner--error {
  background-color: var(--wm-color-error-surface);
  color: var(--wm-color-error);
}

.wm-seller-profile__banner--info {
  background-color: var(--wm-color-brand-surface);
  color: var(--wm-color-ink);
}

.wm-seller-profile__fields {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-seller-profile__subsection {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  padding-top: var(--wm-space-2);
  border-top: 1px solid var(--wm-color-line);
}

.wm-seller-profile__sublabel {
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-ink);
}

.wm-seller-profile__masked-box {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
  padding: var(--wm-space-3);
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-gray);
}

.wm-seller-profile__masked-value {
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 600;
  color: var(--wm-color-ink);
}

.wm-seller-profile__masked-caption {
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-seller-profile__inline-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--wm-space-2);
}

.wm-seller-profile__edit-box {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-seller-profile__clear-notice {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
  padding: var(--wm-space-3);
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-brand-surface);
}

.wm-seller-profile__clear-text {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
}

.wm-seller-profile__actions {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  margin-top: var(--wm-space-2);
}

.wm-seller-profile__footer {
  display: flex;
  justify-content: center;
  padding: var(--wm-space-2) 0;
}
</style>
