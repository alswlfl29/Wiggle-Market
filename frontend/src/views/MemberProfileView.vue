<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import { UiButton, UiDialog, UiStateView, UiTextField } from '../components/ui';
import { fetchMyProfile, updateMyProfile } from '../features/auth/api/authApi';
import RegionSearchSheet from '../features/auth/components/RegionSearchSheet.vue';
import { useAuthSession } from '../features/auth/composables/useAuthSession';
import type {
  MemberProfile,
  MemberProfileUpdateRequest,
  SelectedRegion,
} from '../features/auth/types';
import {
  buildLoginRedirectPath,
  isSafeTradeImageUrl,
} from '../features/trade/utils/tradeDetailState';
import { useUnsavedChangesGuard } from '../lib/navigation';
import { isApiError } from '../types/apiError';

const router = useRouter();
const { logoutVersion, clearAuthSession, setAuthenticatedMember } = useAuthSession();
const member = ref<MemberProfile | null>(null);
const nickname = ref('');
const selectedRegion = ref<SelectedRegion | null>(null);
const regionOpen = ref(false);
const loading = ref(true);
const saving = ref(false);
const status = ref<'ready' | 'unauthenticated' | 'forbidden' | 'error'>('ready');
const nicknameError = ref('');
const saveError = ref('');
const savedModalOpen = ref(false);
const avatarFailed = ref(false);
let controller: AbortController | null = null;

const avatar = computed(() => {
  const url = member.value?.profile_image_url;
  return !avatarFailed.value && isSafeTradeImageUrl(url) ? url : null;
});
const changed = computed(
  () =>
    Boolean(member.value) &&
    (nickname.value !== member.value!.nickname || selectedRegion.value !== null),
);

useUnsavedChangesGuard(changed, {
  shouldBypass: (to) => to.path === '/login',
});

function resetPrivateData() {
  controller?.abort();
  member.value = null;
  nickname.value = '';
  selectedRegion.value = null;
  regionOpen.value = false;
  saving.value = false;
  loading.value = false;
  nicknameError.value = '';
  saveError.value = '';
  savedModalOpen.value = false;
  status.value = 'unauthenticated';
}

function handleAuthError(error: unknown): boolean {
  if (isApiError(error) && error.status === 401) {
    clearAuthSession({ broadcast: true });
    return true;
  }
  return false;
}

async function load() {
  controller?.abort();
  const request = new AbortController();
  controller = request;
  loading.value = true;
  status.value = 'ready';
  try {
    const profile = await fetchMyProfile(request.signal);
    if (request.signal.aborted) return;
    if (profile.role !== 'MEMBER') {
      status.value = 'forbidden';
      return;
    }
    member.value = profile;
    nickname.value = profile.nickname;
    selectedRegion.value = null;
    setAuthenticatedMember(profile);
  } catch (error) {
    if (request.signal.aborted) return;
    if (!handleAuthError(error))
      status.value = isApiError(error) && error.status === 403 ? 'forbidden' : 'error';
  } finally {
    if (!request.signal.aborted) loading.value = false;
  }
}

async function save() {
  if (!member.value || saving.value || !changed.value) return;
  nicknameError.value = '';
  saveError.value = '';
  savedModalOpen.value = false;
  if (!/^[가-힣ㄱ-ㅎㅏ-ㅣa-zA-Z0-9_]{2,20}$/.test(nickname.value) || /^\d+$/.test(nickname.value)) {
    nicknameError.value =
      '닉네임은 한글·영문·숫자·밑줄 2~20자로 입력해 주세요. 숫자만 사용할 수 없어요.';
    return;
  }
  const payload: MemberProfileUpdateRequest = {};
  if (nickname.value !== member.value.nickname) payload.nickname = nickname.value;
  if (selectedRegion.value) {
    payload.region_code = selectedRegion.value.regionCode;
    payload.region_level = selectedRegion.value.regionLevel;
  }
  controller?.abort();
  const request = new AbortController();
  controller = request;
  saving.value = true;
  try {
    const profile = await updateMyProfile(payload, request.signal);
    if (request.signal.aborted) return;
    member.value = profile;
    nickname.value = profile.nickname;
    selectedRegion.value = null;
    setAuthenticatedMember(profile);
    savedModalOpen.value = true;
  } catch (error) {
    if (request.signal.aborted || handleAuthError(error)) return;
    if (isApiError(error) && error.code === 'DUPLICATE_NICKNAME') {
      nicknameError.value = '이미 사용 중인 닉네임이에요.';
    } else if (isApiError(error) && error.status === 403) {
      saveError.value = '프로필을 수정할 권한을 확인하지 못했어요. 다시 로그인한 후 시도해 주세요.';
    } else if (isApiError(error) && error.status === 400) {
      const fieldError = error.fields.find((field) => field.field === 'nickname');
      if (fieldError) nicknameError.value = fieldError.message;
      saveError.value = '입력한 닉네임과 활동지역을 확인해 주세요.';
    } else {
      saveError.value = '프로필을 저장하지 못했어요. 입력은 유지되니 다시 시도해 주세요.';
    }
  } finally {
    if (!request.signal.aborted) saving.value = false;
  }
}

watch(
  [nickname, selectedRegion],
  () => {
    nicknameError.value = '';
    saveError.value = '';
  },
  { flush: 'sync' },
);
watch(logoutVersion, resetPrivateData, { flush: 'sync' });
onMounted(() => void load());
onBeforeUnmount(() => controller?.abort());
</script>

<template>
  <section class="wm-member-profile" data-testid="member-profile">
    <UiStateView v-if="loading" state="loading" title="내 프로필을 불러오고 있어요" />
    <UiStateView
      v-else-if="status === 'unauthenticated'"
      state="empty"
      title="로그인이 필요해요"
      action-label="로그인하기"
      @action="router.replace(buildLoginRedirectPath('/my/profile'))"
    />
    <UiStateView
      v-else-if="status === 'forbidden'"
      state="forbidden"
      title="일반 회원만 프로필을 수정할 수 있어요"
      action-label="마이페이지로"
      @action="router.replace('/my')"
    />
    <UiStateView
      v-else-if="status === 'error'"
      state="error"
      title="프로필을 불러오지 못했어요"
      action-label="다시 시도"
      @action="load"
    />
    <form v-else-if="member" class="wm-member-profile__form" @submit.prevent="save">
      <div class="wm-member-profile__photo">
        <img v-if="avatar" :src="avatar" alt="네이버 프로필 사진" @error="avatarFailed = true" />
        <svg
          v-else
          role="img"
          aria-label="기본 프로필 사진"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          stroke-width="1.6"
        >
          <circle cx="12" cy="8" r="4" />
          <path d="M4 22v-2a8 8 0 0116 0v2" />
        </svg>
      </div>
      <UiTextField
        v-model="nickname"
        label="닉네임"
        :maxlength="20"
        :error="nicknameError"
        :disabled="saving"
        required
      />
      <div class="wm-member-profile__region">
        <p>활동지역</p>
        <p data-testid="profile-region">
          {{ selectedRegion?.displayName || member.region || '지역을 선택해 주세요' }}
        </p>
        <UiButton variant="outlined" :disabled="saving" @click="regionOpen = true"
          >활동지역 검색</UiButton
        >
        <p class="wm-member-profile__hint">
          활동지역을 변경해도 기존 게시글의 지역은 바뀌지 않아요.
        </p>
      </div>
      <p v-if="saveError" role="alert">{{ saveError }}</p>
      <UiButton type="submit" full-width :loading="saving" :disabled="!changed || saving"
        >저장하기</UiButton
      >
    </form>
    <RegionSearchSheet v-model:open="regionOpen" @select="selectedRegion = $event" />
    <UiDialog
      v-model:open="savedModalOpen"
      variant="alert"
      title="프로필을 저장했어요"
      confirm-label="확인"
      @confirm="savedModalOpen = false"
    />
  </section>
</template>

<style scoped>
.wm-member-profile__form {
  display: flex;
  flex-direction: column;
  gap: 24px;
  padding: 20px 0;
}
.wm-member-profile__photo {
  text-align: center;
}
.wm-member-profile__photo img,
.wm-member-profile__photo svg {
  width: 80px;
  height: 80px;
  border-radius: 50%;
  object-fit: cover;
  background: var(--wm-color-surface);
  padding: 8px;
}
.wm-member-profile__hint {
  color: var(--wm-color-sub);
  font-size: 13px;
}
.wm-member-profile__region {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
p {
  margin: 0;
}
</style>
