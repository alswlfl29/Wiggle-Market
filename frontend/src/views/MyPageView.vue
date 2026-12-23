<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { RouterLink, useRouter } from 'vue-router';
import { UiBadge, UiButton, UiDialog, UiStateView, UiToast } from '../components/ui';
import { fetchMyProfile, logoutAuth } from '../features/auth/api/authApi';
import { useAuthSession } from '../features/auth/composables/useAuthSession';
import type { MemberProfile } from '../features/auth/types';
import {
  getMyPageMenusByRole,
  getProfileSubtitle,
  getRoleBadgeTone,
  getRoleLabel,
  resolveMyPageLoadError,
  type MyPageLoadErrorState,
} from '../features/mypage/utils/mypageState';
import {
  buildLoginRedirectPath,
  isSafeTradeImageUrl,
} from '../features/trade/utils/tradeDetailState';
import { isApiError } from '../types/apiError';

const router = useRouter();
const { logoutVersion, setAuthenticatedMember, clearAuthSession } = useAuthSession();

const member = ref<MemberProfile | null>(null);
const loading = ref(true);
const loadError = ref<MyPageLoadErrorState | null>(null);
const logoutDialogOpen = ref(false);
const loggingOut = ref(false);
const avatarError = ref(false);

const toast = reactive({
  open: false,
  message: '',
  variant: 'normal' as 'normal' | 'positive' | 'cautionary' | 'negative',
});

let activeController: AbortController | null = null;

const allowedMenus = computed(() => (member.value ? getMyPageMenusByRole(member.value.role) : []));
const roleLabel = computed(() => (member.value ? getRoleLabel(member.value.role) : ''));
const roleBadgeTone = computed(() =>
  member.value ? getRoleBadgeTone(member.value.role) : 'neutral',
);
const profileSubtitle = computed(() => (member.value ? getProfileSubtitle(member.value) : ''));

const safeAvatarUrl = computed(() => {
  if (avatarError.value) {
    return null;
  }
  const url = member.value?.profile_image_url;
  return isSafeTradeImageUrl(url) ? url!.trim() : null;
});

function showToast(
  message: string,
  variant: 'normal' | 'positive' | 'cautionary' | 'negative' = 'normal',
) {
  toast.open = false;
  toast.message = message;
  toast.variant = variant;
  toast.open = true;
}

async function loadProfile() {
  activeController?.abort();
  const controller = new AbortController();
  activeController = controller;

  loading.value = true;
  loadError.value = null;
  avatarError.value = false;

  try {
    const profile = await fetchMyProfile(controller.signal);
    if (controller.signal.aborted) {
      return;
    }
    member.value = profile;
    setAuthenticatedMember(profile);
  } catch (error) {
    if (controller.signal.aborted || (isApiError(error) && error.isCanceled)) {
      return;
    }
    member.value = null;
    const resolved = resolveMyPageLoadError(error);
    if (resolved.kind === 'unauthenticated') {
      clearAuthSession();
    }
    loadError.value = resolved;
  } finally {
    if (!controller.signal.aborted) {
      loading.value = false;
    }
  }
}

function goToLogin() {
  void router.push(buildLoginRedirectPath('/my'));
}

function goToSellerLogin() {
  void router.push('/seller/login');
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
    member.value = null;
    logoutDialogOpen.value = false;
    await router.replace(buildLoginRedirectPath('/my'));
  } catch {
    logoutDialogOpen.value = false;
    showToast('로그아웃 처리에 실패했어요. 잠시 후 다시 시도해 주세요.', 'negative');
  } finally {
    loggingOut.value = false;
  }
}

watch(
  logoutVersion,
  () => {
    activeController?.abort();
    loading.value = false;
    member.value = null;
    loadError.value = {
      kind: 'unauthenticated',
      title: '로그인이 필요해요',
      description: '마이페이지와 내 활동 내역을 확인하려면 로그인해 주세요.',
    };
  },
  { flush: 'sync' },
);

onMounted(() => {
  void loadProfile();
});

onBeforeUnmount(() => {
  activeController?.abort();
});
</script>

<template>
  <div class="wm-mypage" data-testid="mypage-view">
    <header class="wm-mypage__header">
      <h1 class="wm-mypage__title">마이페이지</h1>
    </header>

    <UiStateView
      v-if="loading"
      state="loading"
      title="내 정보를 불러오고 있어요"
      description="역할에 맞는 마이페이지 메뉴를 준비하는 중이에요."
      :skeleton-count="4"
    />

    <UiStateView
      v-else-if="loadError && loadError.kind === 'unauthenticated'"
      state="empty"
      :title="loadError.title"
      :description="loadError.description"
      action-label="로그인하기"
      secondary-action-label="판매업체 로그인"
      action-tone="brand"
      data-testid="mypage-unauthenticated"
      @action="goToLogin"
      @secondary-action="goToSellerLogin"
    />

    <UiStateView
      v-else-if="loadError"
      :state="loadError.kind === 'forbidden' ? 'forbidden' : 'error'"
      :title="loadError.title"
      :description="loadError.description"
      action-label="다시 시도"
      action-tone="brand"
      data-testid="mypage-error"
      @action="loadProfile"
    />

    <template v-else-if="member">
      <section class="wm-mypage__profile" aria-label="내 프로필" data-testid="mypage-profile-card">
        <div class="wm-mypage__profile-head">
          <div class="wm-mypage__avatar" aria-hidden="true">
            <img
              v-if="safeAvatarUrl"
              :src="safeAvatarUrl"
              :alt="`${member.nickname} 프로필 사진`"
              class="wm-mypage__avatar-image"
              @error="avatarError = true"
            />
            <svg
              v-else
              class="wm-mypage__avatar-icon"
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              stroke-width="1.8"
            >
              <circle cx="12" cy="8.5" r="3.5" />
              <path d="M5.5 19c1.2-3.1 3.7-4.7 6.5-4.7s5.3 1.6 6.5 4.7" stroke-linecap="round" />
            </svg>
          </div>

          <div class="wm-mypage__identity">
            <div class="wm-mypage__name-row">
              <h2 class="wm-mypage__nickname" data-testid="mypage-nickname">
                {{ member.nickname }}
              </h2>
              <UiBadge
                :label="roleLabel"
                :tone="roleBadgeTone"
                variant="soft"
                size="small"
                data-testid="mypage-role-badge"
              />
            </div>
            <p class="wm-mypage__subtitle" data-testid="mypage-subtitle">
              {{ profileSubtitle }}
            </p>
          </div>
        </div>

        <dl class="wm-mypage__account-meta" aria-label="본인 계정 정보">
          <div class="wm-mypage__meta-row">
            <dt class="wm-mypage__meta-label">이메일</dt>
            <dd class="wm-mypage__meta-value">{{ member.email }}</dd>
          </div>
          <div class="wm-mypage__meta-row">
            <dt class="wm-mypage__meta-label">연락처</dt>
            <dd class="wm-mypage__meta-value">{{ member.phone }}</dd>
          </div>
        </dl>
      </section>

      <nav class="wm-mypage__menu" aria-label="마이페이지 메뉴" data-testid="mypage-menu-list">
        <ul class="wm-mypage__menu-items">
          <li v-for="menu in allowedMenus" :key="menu.key" class="wm-mypage__menu-item">
            <RouterLink
              :to="menu.to"
              class="wm-mypage__menu-link"
              :data-testid="`mypage-menu-${menu.key}`"
            >
              <span class="wm-mypage__menu-text">
                <span class="wm-mypage__menu-title">{{ menu.label }}</span>
                <span class="wm-mypage__menu-desc">{{ menu.description }}</span>
              </span>
              <svg
                class="wm-mypage__chevron"
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                stroke-width="2"
                aria-hidden="true"
              >
                <path d="M9 6l6 6-6 6" stroke-linecap="round" stroke-linejoin="round" />
              </svg>
            </RouterLink>
          </li>
        </ul>
      </nav>

      <div class="wm-mypage__footer">
        <UiButton
          variant="text"
          tone="neutral"
          size="medium"
          :loading="loggingOut"
          data-testid="mypage-logout-button"
          @click="openLogoutDialog"
        >
          로그아웃
        </UiButton>
      </div>
    </template>

    <UiDialog
      v-model:open="logoutDialogOpen"
      title="로그아웃할까요?"
      description="현재 기기에서 로그아웃하고 로그인 화면으로 이동합니다."
      variant="confirm"
      confirm-label="로그아웃"
      cancel-label="취소"
      confirm-tone="danger"
      :loading="loggingOut"
      @confirm="confirmLogout"
    />

    <UiToast v-model:open="toast.open" :message="toast.message" :variant="toast.variant" />
  </div>
</template>

<style scoped>
.wm-mypage {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.wm-mypage__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.wm-mypage__title {
  margin: 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-mypage__profile {
  display: flex;
  flex-direction: column;
  gap: 16px;
  padding: 20px 16px;
  border-radius: 12px;
  border: 1px solid #eeeeee;
  background-color: #ffffff;
}

.wm-mypage__profile-head {
  display: flex;
  align-items: center;
  gap: 14px;
}

.wm-mypage__avatar {
  flex-shrink: 0;
  width: 56px;
  height: 56px;
  border-radius: 9999px;
  background-color: #f5f5f5;
  color: #616161;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
}

.wm-mypage__avatar-image {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.wm-mypage__avatar-icon {
  width: 28px;
  height: 28px;
}

.wm-mypage__identity {
  min-width: 0;
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.wm-mypage__name-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.wm-mypage__nickname {
  margin: 0;
  font-size: 20px;
  line-height: 28px;
  font-weight: 700;
  color: #222222;
  word-break: break-word;
}

.wm-mypage__subtitle {
  margin: 0;
  font-size: 14px;
  line-height: 20px;
  color: #616161;
}

.wm-mypage__account-meta {
  margin: 0;
  padding-top: 12px;
  border-top: 1px solid #eeeeee;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.wm-mypage__meta-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  font-size: 13px;
  line-height: 18px;
}

.wm-mypage__meta-label {
  color: #9e9e9e;
  flex-shrink: 0;
}

.wm-mypage__meta-value {
  margin: 0;
  color: #616161;
  text-align: right;
  word-break: break-all;
}

.wm-mypage__menu {
  border-radius: 12px;
  border: 1px solid #eeeeee;
  background-color: #ffffff;
  overflow: hidden;
}

.wm-mypage__menu-items {
  list-style: none;
  margin: 0;
  padding: 0;
}

.wm-mypage__menu-item + .wm-mypage__menu-item {
  border-top: 1px solid #eeeeee;
}

.wm-mypage__menu-link {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 64px;
  padding: 14px 16px;
  color: #222222;
  text-decoration: none;
  background-color: #ffffff;
}

.wm-mypage__menu-link:hover {
  background-color: #fafafa;
}

.wm-mypage__menu-link:focus-visible {
  outline: 2px solid #067dfd;
  outline-offset: -2px;
}

.wm-mypage__menu-text {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.wm-mypage__menu-title {
  font-size: 16px;
  line-height: 24px;
  font-weight: 600;
  color: #222222;
}

.wm-mypage__menu-desc {
  font-size: 13px;
  line-height: 18px;
  color: #616161;
}

.wm-mypage__chevron {
  flex-shrink: 0;
  width: 20px;
  height: 20px;
  color: #9e9e9e;
}

.wm-mypage__footer {
  display: flex;
  justify-content: center;
  padding: 4px 0 8px;
}
</style>
