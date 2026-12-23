<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  UiBadge,
  UiBottomSheet,
  UiButton,
  UiChip,
  UiDialog,
  UiSelect,
  UiStateView,
  UiStickyActionBar,
  UiTextArea,
  UiTextField,
  type UiSelectOption,
} from '../components/ui';
import { fetchMyProfile } from '../features/auth/api/authApi';
import { useAuthSession } from '../features/auth/composables/useAuthSession';
import { fetchExploreCategories } from '../features/explore/api/exploreApi';
import { tradeListCache } from '../features/explore/state/exploreListCache';
import type { ExploreCategoryItem } from '../features/explore/types';
import { fetchTradeDetail } from '../features/trade/api/tradeDetailApi';
import {
  createTradePost,
  deleteTradePost,
  fetchMyTradePosts,
  updateTradePost,
  uploadTradeImage,
} from '../features/trade/api/tradeWriteApi';
import TradeImageUploader from '../features/trade/components/TradeImageUploader.vue';
import TradeRegionPickerSheet, {
  type SelectedTradeRegion,
} from '../features/trade/components/TradeRegionPickerSheet.vue';
import type {
  MyTradePostItem,
  TradeDetail,
  TradeFormFieldErrors,
  TradeFormImageItem,
  TradeStatus,
  TradeType,
} from '../features/trade/types';
import {
  buildLoginRedirectPath,
  formatTradePrice,
  formatTradeRegion,
  formatTradeTimestamp,
  getTradeStatusBadge,
  type ViewerRole,
} from '../features/trade/utils/tradeDetailState';
import {
  buildTradeCreatePayload,
  buildTradeUpdatePayload,
  countCodePoints,
  describeLockedTradeStatus,
  extractRegionIdFromDetail,
  findParentCategoryIdForChild,
  formatTradeUploadError,
  MAX_TRADE_BODY_LENGTH,
  MAX_TRADE_TITLE_LENGTH,
  parseTradePriceInput,
  resolveTradeSubmitError,
  validateTradeImageSelection,
  validateTradeWriteForm,
} from '../features/trade/utils/tradeWriteForm';
import { useUnsavedChangesGuard } from '../lib/navigation';
import { isApiError } from '../types/apiError';

const route = useRoute();
const router = useRouter();
const { currentMember, setAuthenticatedMember } = useAuthSession();

const isEditMode = computed(() => route.name === 'trade-edit');
const postId = computed(() => (isEditMode.value ? String(route.params.id ?? '').trim() : ''));

const loading = ref(true);
const viewerRole = ref<ViewerRole>(currentMember.value?.role ?? 'GUEST');
const pageError = ref<{
  kind: 'UNAUTHENTICATED' | 'FORBIDDEN' | 'NOT_FOUND' | 'LOCKED' | 'GENERIC';
  title: string;
  description: string;
  status?: TradeStatus;
} | null>(null);

const categories = ref<ExploreCategoryItem[]>([]);
const categoryLoadError = ref<string | null>(null);
const originalTrade = ref<TradeDetail | null>(null);

// Form state
const tradeType = ref<TradeType>('USED');
const title = ref('');
const parentCategoryId = ref('');
const categoryId = ref('');
const priceInput = ref('');
const body = ref('');
const regionId = ref('');
const regionLabel = ref('');
const meetingPlace = ref('');
const images = ref<TradeFormImageItem[]>([]);

const fieldErrors = ref<TradeFormFieldErrors>({});
const uploadError = ref<string | null>(null);

const isFormDirty = computed(() => {
  if (loading.value || pageError.value) {
    return false;
  }
  if (isEditMode.value && originalTrade.value) {
    const formValues = {
      tradeType: tradeType.value,
      title: title.value,
      categoryId: categoryId.value,
      priceInput: priceInput.value,
      body: body.value,
      regionId: regionId.value,
      meetingPlace: meetingPlace.value,
      images: images.value,
    };
    const parsedPrice = parseTradePriceInput(priceInput.value) ?? originalTrade.value.price;
    return (
      Object.keys(buildTradeUpdatePayload(originalTrade.value, formValues, parsedPrice)).length > 0
    );
  }
  return (
    title.value.trim().length > 0 ||
    body.value.trim().length > 0 ||
    priceInput.value.trim().length > 0 ||
    categoryId.value.length > 0 ||
    meetingPlace.value.trim().length > 0 ||
    images.value.length > 0
  );
});

const { allowNextNavigation } = useUnsavedChangesGuard(isFormDirty, {
  shouldBypass: (to) => to.path === '/login',
});
const uploading = ref(false);
const submitting = ref(false);
const deleting = ref(false);

const submitBanner = ref<{
  tone: 'error' | 'warning';
  kind: 'GENERIC' | 'CONFLICT' | 'RESPONSE_LOST' | 'UNAUTHENTICATED' | 'NO_CHANGES';
  title: string;
  description: string;
  latestStatus?: TradeStatus;
} | null>(null);

const regionPickerOpen = ref(false);
const deleteDialogOpen = ref(false);

// Response-lost: check my posts sheet
const myPostsSheetOpen = ref(false);
const myPostsLoading = ref(false);
const myPostsError = ref<string | null>(null);
const myPosts = ref<MyTradePostItem[]>([]);

let initAbort: AbortController | null = null;
let myPostsAbort: AbortController | null = null;
let initToken = 0;

const titleLength = computed(() => countCodePoints(title.value.trim()));
const bodyLength = computed(() => countCodePoints(body.value.trim()));

const parentCategoryOptions = computed<UiSelectOption[]>(() =>
  categories.value.map((parent) => ({
    label: parent.name,
    value: parent.id,
  })),
);

const childCategoryOptions = computed<UiSelectOption[]>(() => {
  const parent = categories.value.find((item) => item.id === parentCategoryId.value);
  if (!parent || !Array.isArray(parent.children)) {
    return [];
  }
  return parent.children.map((child) => ({
    label: child.name,
    value: child.id,
  }));
});

const showZeroWonUsedHint = computed(() => {
  if (tradeType.value !== 'USED') {
    return false;
  }
  const parsed = parseTradePriceInput(priceInput.value);
  return parsed === 0;
});

const canDeleteCurrentPost = computed(
  () =>
    isEditMode.value &&
    Boolean(originalTrade.value?.viewer.can_delete) &&
    originalTrade.value?.status === 'AVAILABLE' &&
    submitBanner.value?.kind !== 'CONFLICT',
);

const canSubmitForm = computed(
  () => !loading.value && !pageError.value && !uploading.value && !deleting.value,
);

function clearFieldError(field: keyof TradeFormFieldErrors) {
  if (fieldErrors.value[field]) {
    const next = { ...fieldErrors.value };
    delete next[field];
    fieldErrors.value = next;
  }
}

function handleSelectTradeType(nextType: TradeType) {
  if (submitting.value || deleting.value) {
    return;
  }
  tradeType.value = nextType;
  clearFieldError('trade_type');
  clearFieldError('price');
  if (nextType === 'GIVEAWAY') {
    priceInput.value = '0';
  } else if (priceInput.value === '0') {
    priceInput.value = '';
  }
}

function handleConvertToGiveaway() {
  handleSelectTradeType('GIVEAWAY');
}

function handleParentCategoryChange(nextParentId: string) {
  parentCategoryId.value = nextParentId;
  categoryId.value = '';
  clearFieldError('category_id');
}

function handleChildCategoryChange(nextChildId: string) {
  categoryId.value = nextChildId;
  clearFieldError('category_id');
}

function handleRegionSelected(region: SelectedTradeRegion) {
  regionId.value = region.id;
  regionLabel.value = region.label;
  clearFieldError('region_id');
}

async function handleSelectImageFiles(selectedFiles: File[]) {
  if (uploading.value || submitting.value || deleting.value) {
    return;
  }
  uploadError.value = null;
  clearFieldError('image_ids');

  const batchCheck = validateTradeImageSelection(images.value.length, selectedFiles);
  if (!batchCheck.valid) {
    uploadError.value = batchCheck.error;
    return;
  }

  uploading.value = true;
  try {
    for (const file of batchCheck.accepted) {
      const uploaded = await uploadTradeImage(file);
      images.value = [
        ...images.value,
        {
          id: uploaded.id,
          content_url: uploaded.content_url,
          mime_type: uploaded.mime_type,
          byte_size: uploaded.byte_size,
          file_name: file.name,
        },
      ];
    }
  } catch (error) {
    // 업로드만 실패 시 기존 입력과 기존 업로드 완료 사진을 그대로 보존한다.
    uploadError.value = formatTradeUploadError(error);
  } finally {
    uploading.value = false;
  }
}

function handleSetRepresentativeImage(index: number) {
  if (index <= 0 || index >= images.value.length) {
    return;
  }
  const next = [...images.value];
  const [target] = next.splice(index, 1);
  if (target) {
    next.unshift(target);
    images.value = next;
  }
  uploadError.value = null;
}

function handleMoveImage(fromIndex: number, toIndex: number) {
  if (
    fromIndex < 0 ||
    toIndex < 0 ||
    fromIndex >= images.value.length ||
    toIndex >= images.value.length ||
    fromIndex === toIndex
  ) {
    return;
  }
  const next = [...images.value];
  const [moved] = next.splice(fromIndex, 1);
  if (moved) {
    next.splice(toIndex, 0, moved);
    images.value = next;
  }
  uploadError.value = null;
}

function handleRemoveImage(index: number) {
  if (index < 0 || index >= images.value.length) {
    return;
  }
  images.value = images.value.filter((_, idx) => idx !== index);
  uploadError.value = null;
  clearFieldError('image_ids');
}

function applyTradeDetailToForm(detail: TradeDetail) {
  originalTrade.value = detail;
  tradeType.value = detail.trade_type;
  title.value = detail.title;
  body.value = detail.body;
  categoryId.value = detail.category_id;
  parentCategoryId.value = findParentCategoryIdForChild(categories.value, detail.category_id);
  priceInput.value = detail.trade_type === 'GIVEAWAY' ? '0' : String(detail.price);
  regionId.value = extractRegionIdFromDetail(detail.region);
  regionLabel.value = formatTradeRegion(detail.region);
  meetingPlace.value = detail.meeting_place ?? '';
  images.value = (detail.images ?? []).map((file) => ({
    id: file.id,
    content_url: file.content_url,
    mime_type: file.mime_type,
    byte_size: file.byte_size,
  }));
}

async function resolveCurrentRole(signal: AbortSignal): Promise<ViewerRole> {
  if (currentMember.value?.role) {
    return currentMember.value.role;
  }
  try {
    const profile = await fetchMyProfile(signal);
    if (signal.aborted) {
      return 'GUEST';
    }
    setAuthenticatedMember(profile);
    return profile.role;
  } catch {
    return 'GUEST';
  }
}

async function loadInitialData() {
  initAbort?.abort();
  initAbort = new AbortController();
  const signal = initAbort.signal;
  const token = ++initToken;

  loading.value = true;
  pageError.value = null;
  submitBanner.value = null;
  fieldErrors.value = {};
  uploadError.value = null;
  categoryLoadError.value = null;
  deleteDialogOpen.value = false;

  const role = await resolveCurrentRole(signal);
  if (token !== initToken || signal.aborted) {
    return;
  }
  viewerRole.value = role;

  if (role === 'GUEST') {
    pageError.value = {
      kind: 'UNAUTHENTICATED',
      title: '로그인이 필요해요',
      description: isEditMode.value
        ? '게시글을 수정하거나 삭제하려면 일반 회원으로 로그인해 주세요.'
        : '나눔·중고 글을 작성하려면 일반 회원으로 로그인해 주세요.',
    };
    loading.value = false;
    return;
  }

  if (role !== 'MEMBER') {
    pageError.value = {
      kind: 'FORBIDDEN',
      title: '일반 회원만 이용할 수 있어요',
      description: '판매업체나 관리자 계정에서는 나눔·중고 글을 등록·수정·삭제할 수 없어요.',
    };
    loading.value = false;
    return;
  }

  try {
    const loadedCategories = await fetchExploreCategories(signal);
    if (token !== initToken || signal.aborted) {
      return;
    }
    categories.value = loadedCategories;
  } catch {
    if (token !== initToken || signal.aborted) {
      return;
    }
    categoryLoadError.value = '카테고리 목록을 불러오지 못했어요. 새로고침 후 다시 시도해 주세요.';
  }

  if (!isEditMode.value) {
    originalTrade.value = null;
    loading.value = false;
    return;
  }

  if (!postId.value) {
    pageError.value = {
      kind: 'NOT_FOUND',
      title: '게시글을 찾을 수 없어요',
      description: '삭제되었거나 존재하지 않는 게시글이에요.',
    };
    loading.value = false;
    return;
  }

  try {
    const detail = await fetchTradeDetail(postId.value, signal);
    if (token !== initToken || signal.aborted) {
      return;
    }

    if (!detail.viewer.is_author) {
      pageError.value = {
        kind: 'FORBIDDEN',
        title: '본인이 작성한 글만 수정·삭제할 수 있어요',
        description: '다른 회원이 작성한 게시글은 수정하거나 삭제할 수 없어요.',
      };
      loading.value = false;
      return;
    }

    if (detail.status !== 'AVAILABLE' || (!detail.viewer.can_edit && !detail.viewer.can_delete)) {
      const locked = describeLockedTradeStatus(detail.status);
      pageError.value = {
        kind: 'LOCKED',
        title: locked.title,
        description: locked.description,
        status: detail.status,
      };
      loading.value = false;
      return;
    }

    applyTradeDetailToForm(detail);

    if (route.query.mode === 'delete' && detail.viewer.can_delete) {
      deleteDialogOpen.value = true;
    }
  } catch (error) {
    if (token !== initToken || signal.aborted || (isApiError(error) && error.isCanceled)) {
      return;
    }
    if (isApiError(error) && (error.status === 404 || error.code === 'RESOURCE_NOT_FOUND')) {
      pageError.value = {
        kind: 'NOT_FOUND',
        title: '삭제되었거나 찾을 수 없는 게시글이에요',
        description: '이미 삭제되었거나 접근할 수 없는 게시글이에요.',
      };
    } else {
      pageError.value = {
        kind: 'GENERIC',
        title: '게시글 정보를 불러오지 못했어요',
        description:
          isApiError(error) && error.message
            ? error.message
            : '네트워크 상태를 확인한 뒤 다시 시도해 주세요.',
      };
    }
  } finally {
    if (token === initToken) {
      loading.value = false;
    }
  }
}

async function refreshConflictStatus(targetPostId: string, fallbackDescription: string) {
  try {
    const latest = await fetchTradeDetail(targetPostId);
    const locked = describeLockedTradeStatus(latest.status);
    submitBanner.value = {
      tone: 'warning',
      kind: 'CONFLICT',
      title: locked.title,
      description: `${locked.description} 입력하신 내용과 사진은 화면에 그대로 남아 있어요.`,
      latestStatus: latest.status,
    };
  } catch {
    submitBanner.value = {
      tone: 'warning',
      kind: 'CONFLICT',
      title: '현재 상태에서는 수정·삭제할 수 없어요',
      description: `${fallbackDescription} 입력하신 내용과 사진은 화면에 그대로 남아 있어요.`,
    };
  }
}

async function handleSubmit() {
  if (submitting.value || deleting.value || uploading.value) {
    return;
  }

  submitBanner.value = null;
  uploadError.value = null;

  const formValues = {
    tradeType: tradeType.value,
    title: title.value,
    body: body.value,
    categoryId: categoryId.value,
    regionId: regionId.value,
    priceInput: tradeType.value === 'GIVEAWAY' ? '0' : priceInput.value,
    meetingPlace: meetingPlace.value,
    images: images.value,
  };

  const validation = validateTradeWriteForm(formValues, categories.value);
  fieldErrors.value = validation.errors;
  if (!validation.valid || validation.parsedPrice === null) {
    submitBanner.value = {
      tone: 'error',
      kind: 'GENERIC',
      title: '입력 항목을 확인해 주세요',
      description: '필수 항목이나 형식 오류가 있어요. 안내 문구를 확인한 뒤 다시 시도해 주세요.',
    };
    return;
  }

  if (isEditMode.value && originalTrade.value) {
    const updatePayload = buildTradeUpdatePayload(
      originalTrade.value,
      formValues,
      validation.parsedPrice,
    );
    if (Object.keys(updatePayload).length === 0) {
      submitBanner.value = {
        tone: 'warning',
        kind: 'NO_CHANGES',
        title: '변경된 내용이 없어요',
        description: '수정할 항목을 변경한 뒤 저장해 주세요.',
      };
      return;
    }

    submitting.value = true;
    try {
      const updated = await updateTradePost(postId.value, updatePayload);
      tradeListCache.clear();
      allowNextNavigation();
      await router.replace(`/trades/${encodeURIComponent(updated.id)}`);
    } catch (error) {
      const resolved = resolveTradeSubmitError(error, 'edit');
      fieldErrors.value = { ...fieldErrors.value, ...resolved.fieldErrors };
      if (resolved.kind === 'CONFLICT') {
        await refreshConflictStatus(postId.value, resolved.description);
      } else if (resolved.kind === 'UNAUTHENTICATED') {
        submitBanner.value = {
          tone: 'error',
          kind: 'UNAUTHENTICATED',
          title: resolved.title,
          description: resolved.description,
        };
      } else {
        submitBanner.value = {
          tone: 'error',
          kind: 'GENERIC',
          title: resolved.title,
          description: resolved.description,
        };
      }
    } finally {
      submitting.value = false;
    }
    return;
  }

  // 등록 모드 (TRADE-03): UUID 멱등키가 없으므로 자동 재등록을 수행하지 않는다.
  const createPayload = buildTradeCreatePayload(formValues, validation.parsedPrice);
  submitting.value = true;
  try {
    const created = await createTradePost(createPayload);
    tradeListCache.clear();
    allowNextNavigation();
    await router.replace(`/trades/${encodeURIComponent(created.id)}`);
  } catch (error) {
    const resolved = resolveTradeSubmitError(error, 'create');
    fieldErrors.value = { ...fieldErrors.value, ...resolved.fieldErrors };
    if (resolved.kind === 'RESPONSE_LOST') {
      submitBanner.value = {
        tone: 'warning',
        kind: 'RESPONSE_LOST',
        title: resolved.title,
        description: resolved.description,
      };
    } else if (resolved.kind === 'UNAUTHENTICATED') {
      submitBanner.value = {
        tone: 'error',
        kind: 'UNAUTHENTICATED',
        title: resolved.title,
        description: resolved.description,
      };
    } else {
      submitBanner.value = {
        tone: 'error',
        kind: 'GENERIC',
        title: resolved.title,
        description: resolved.description,
      };
    }
  } finally {
    submitting.value = false;
  }
}

function handleOpenDeleteDialog() {
  if (!canDeleteCurrentPost.value || submitting.value || deleting.value) {
    return;
  }
  deleteDialogOpen.value = true;
}

async function handleConfirmDelete() {
  if (!postId.value || deleting.value || submitting.value) {
    return;
  }
  deleting.value = true;
  submitBanner.value = null;
  try {
    await deleteTradePost(postId.value);
    deleteDialogOpen.value = false;
    tradeListCache.clear();
    allowNextNavigation();
    await router.replace('/trades');
  } catch (error) {
    deleteDialogOpen.value = false;
    const resolved = resolveTradeSubmitError(error, 'delete');
    if (resolved.kind === 'CONFLICT') {
      await refreshConflictStatus(postId.value, resolved.description);
    } else if (resolved.kind === 'UNAUTHENTICATED') {
      submitBanner.value = {
        tone: 'error',
        kind: 'UNAUTHENTICATED',
        title: resolved.title,
        description: resolved.description,
      };
    } else {
      submitBanner.value = {
        tone: 'error',
        kind: 'GENERIC',
        title: resolved.title,
        description: resolved.description,
      };
    }
  } finally {
    deleting.value = false;
  }
}

async function handleOpenMyPostsCheck() {
  myPostsSheetOpen.value = true;
  myPostsLoading.value = true;
  myPostsError.value = null;
  myPostsAbort?.abort();
  myPostsAbort = new AbortController();

  try {
    const page = await fetchMyTradePosts({ page: 1, size: 10 }, myPostsAbort.signal);
    if (myPostsAbort.signal.aborted) {
      return;
    }
    myPosts.value = page.items;
  } catch (error) {
    if (isApiError(error) && error.isCanceled) {
      return;
    }
    myPostsError.value =
      isApiError(error) && error.message
        ? error.message
        : '내 글 목록을 불러오지 못했어요. 나눔·중고 목록에서 다시 확인해 주세요.';
  } finally {
    myPostsLoading.value = false;
  }
}

function handleGoToLogin() {
  void router.push(buildLoginRedirectPath(route.fullPath));
}

function handleGoToList() {
  void router.push('/trades');
}

function handleGoToDetail(targetPostId: string) {
  myPostsSheetOpen.value = false;
  void router.push(`/trades/${encodeURIComponent(targetPostId)}`);
}

function handleGoToAuthorMessages() {
  if (!postId.value) {
    void router.push('/messages');
    return;
  }
  void router.push(`/messages?perspective=AUTHOR&post_id=${encodeURIComponent(postId.value)}`);
}

watch(
  [isEditMode, postId],
  () => {
    void loadInitialData();
  },
  { immediate: true },
);

onBeforeUnmount(() => {
  initAbort?.abort();
  myPostsAbort?.abort();
});
</script>

<template>
  <div class="wm-trade-write" data-testid="trade-write-page">
    <UiStateView
      v-if="loading"
      state="loading"
      :title="isEditMode ? '게시글 정보를 불러오는 중' : '글쓰기 화면을 준비하는 중'"
      description="카테고리와 입력 정보를 확인하고 있어요."
      :skeleton-count="4"
      compact
      data-testid="trade-write-loading"
    />

    <section
      v-else-if="pageError"
      class="wm-trade-write__blocked"
      data-testid="trade-write-blocked"
    >
      <UiStateView
        :state="
          pageError.kind === 'FORBIDDEN' || pageError.kind === 'UNAUTHENTICATED'
            ? 'forbidden'
            : pageError.kind === 'NOT_FOUND'
              ? 'empty'
              : 'error'
        "
        :title="pageError.title"
        :description="pageError.description"
        :action-label="
          pageError.kind === 'UNAUTHENTICATED'
            ? '로그인하러 가기'
            : pageError.kind === 'GENERIC'
              ? '다시 시도'
              : undefined
        "
        compact
        @action="pageError.kind === 'UNAUTHENTICATED' ? handleGoToLogin() : loadInitialData()"
      />

      <div class="wm-trade-write__blocked-actions">
        <UiButton
          v-if="pageError.kind === 'LOCKED'"
          variant="solid"
          tone="brand"
          size="large"
          full-width
          data-testid="trade-write-locked-messages-button"
          @click="handleGoToAuthorMessages"
        >
          받은 쪽지 확인
        </UiButton>
        <UiButton
          v-if="pageError.kind === 'LOCKED' && postId"
          variant="outlined"
          tone="neutral"
          size="large"
          full-width
          data-testid="trade-write-locked-detail-button"
          @click="handleGoToDetail(postId)"
        >
          게시글 상세로 돌아가기
        </UiButton>
        <UiButton
          variant="outlined"
          tone="neutral"
          size="large"
          full-width
          data-testid="trade-write-list-button"
          @click="handleGoToList"
        >
          나눔·중고 목록으로
        </UiButton>
      </div>
    </section>

    <form
      v-else
      class="wm-trade-write__form"
      novalidate
      data-testid="trade-write-form"
      @submit.prevent="handleSubmit"
    >
      <header class="wm-trade-write__header">
        <h1 class="wm-trade-write__title" data-testid="trade-write-heading">
          {{ isEditMode ? '게시글 내용을 수정해 주세요' : '다음 가족에게 이어주세요' }}
        </h1>
        <p class="wm-trade-write__subtitle">
          {{
            isEditMode
              ? '거래 가능 상태일 때만 내용과 사진을 수정하거나 삭제할 수 있어요.'
              : '사진과 설명으로 물건의 상태를 알려주세요.'
          }}
        </p>
      </header>

      <div
        v-if="submitBanner"
        class="wm-trade-write__banner"
        :class="{
          'wm-trade-write__banner--error': submitBanner.tone === 'error',
          'wm-trade-write__banner--warning': submitBanner.tone === 'warning',
        }"
        role="alert"
        :data-banner-kind="submitBanner.kind"
        data-testid="trade-write-submit-banner"
      >
        <p class="wm-trade-write__banner-title">{{ submitBanner.title }}</p>
        <p class="wm-trade-write__banner-desc">{{ submitBanner.description }}</p>

        <div v-if="submitBanner.kind === 'RESPONSE_LOST'" class="wm-trade-write__banner-actions">
          <UiButton
            type="button"
            variant="solid"
            tone="brand"
            size="small"
            data-testid="trade-write-check-my-posts-button"
            @click="handleOpenMyPostsCheck"
          >
            내 글 확인
          </UiButton>
          <UiButton
            type="button"
            variant="outlined"
            tone="neutral"
            size="small"
            data-testid="trade-write-response-lost-list-button"
            @click="handleGoToList"
          >
            목록으로 이동
          </UiButton>
        </div>

        <div v-else-if="submitBanner.kind === 'CONFLICT'" class="wm-trade-write__banner-actions">
          <UiButton
            type="button"
            variant="solid"
            tone="brand"
            size="small"
            data-testid="trade-write-conflict-detail-button"
            @click="handleGoToDetail(postId)"
          >
            게시글 상세 확인
          </UiButton>
          <UiButton
            type="button"
            variant="outlined"
            tone="neutral"
            size="small"
            data-testid="trade-write-conflict-messages-button"
            @click="handleGoToAuthorMessages"
          >
            받은 쪽지 확인
          </UiButton>
        </div>

        <div
          v-else-if="submitBanner.kind === 'UNAUTHENTICATED'"
          class="wm-trade-write__banner-actions"
        >
          <UiButton
            type="button"
            variant="solid"
            tone="brand"
            size="small"
            @click="handleGoToLogin"
          >
            로그인하러 가기
          </UiButton>
        </div>
      </div>

      <TradeImageUploader
        :images="images"
        :uploading="uploading"
        :disabled="submitting || deleting"
        :error="uploadError || fieldErrors.image_ids || null"
        @select-files="handleSelectImageFiles"
        @set-representative="handleSetRepresentativeImage"
        @move-image="handleMoveImage"
        @remove-image="handleRemoveImage"
      />

      <section class="wm-trade-write__field-group" aria-label="거래 유형 선택">
        <span class="wm-trade-write__field-label">거래 유형 *</span>
        <div
          class="wm-trade-write__type-chips"
          role="group"
          aria-label="나눔 또는 중고거래 선택"
          data-testid="trade-type-selector"
        >
          <UiChip
            label="중고거래"
            value="USED"
            size="medium"
            tone="brand"
            variant="filled"
            :selected="tradeType === 'USED'"
            :show-checkmark="false"
            data-testid="trade-type-used"
            @click="handleSelectTradeType('USED')"
          />
          <UiChip
            label="나눔"
            value="GIVEAWAY"
            size="medium"
            tone="brand"
            variant="filled"
            :selected="tradeType === 'GIVEAWAY'"
            :show-checkmark="false"
            data-testid="trade-type-giveaway"
            @click="handleSelectTradeType('GIVEAWAY')"
          />
        </div>
        <p v-if="fieldErrors.trade_type" class="wm-trade-write__inline-error" role="alert">
          {{ fieldErrors.trade_type }}
        </p>
      </section>

      <UiTextField
        v-model="title"
        label="제목"
        placeholder="아이 원목 장난감 정리해요"
        required
        :disabled="submitting || deleting"
        :error="fieldErrors.title"
        :hint="`${titleLength}/${MAX_TRADE_TITLE_LENGTH}자`"
        data-testid="trade-title-input"
        @update:model-value="clearFieldError('title')"
      />

      <section class="wm-trade-write__category-group" aria-label="품목 카테고리 선택">
        <p v-if="categoryLoadError" class="wm-trade-write__inline-error" role="alert">
          {{ categoryLoadError }}
        </p>
        <div class="wm-trade-write__category-grid">
          <UiSelect
            :model-value="parentCategoryId"
            :options="parentCategoryOptions"
            label="카테고리 대분류"
            placeholder="대분류 선택"
            required
            :disabled="submitting || deleting || parentCategoryOptions.length === 0"
            data-testid="trade-parent-category-select"
            @update:model-value="handleParentCategoryChange"
          />
          <UiSelect
            :model-value="categoryId"
            :options="childCategoryOptions"
            label="세부 품목"
            placeholder="세부 품목 선택"
            required
            :disabled="submitting || deleting || childCategoryOptions.length === 0"
            :error="fieldErrors.category_id"
            data-testid="trade-child-category-select"
            @update:model-value="handleChildCategoryChange"
          />
        </div>
      </section>

      <div class="wm-trade-write__price-group">
        <UiTextField
          v-model="priceInput"
          label="가격 (원)"
          :placeholder="tradeType === 'GIVEAWAY' ? '0' : '15000'"
          inputmode="numeric"
          required
          :disabled="submitting || deleting || tradeType === 'GIVEAWAY'"
          :error="fieldErrors.price"
          :hint="
            tradeType === 'GIVEAWAY'
              ? '나눔 거래는 0원으로 자동 등록돼요.'
              : '숫자만 입력해 주세요 (0 ~ 10,000,000원).'
          "
          data-testid="trade-price-input"
          @update:model-value="clearFieldError('price')"
        />

        <div
          v-if="showZeroWonUsedHint"
          class="wm-trade-write__zero-hint"
          role="status"
          data-testid="trade-zero-price-hint"
        >
          <span>0원으로 올리려면 '나눔' 유형으로 전환할 수 있어요.</span>
          <button
            type="button"
            class="wm-trade-write__zero-hint-btn"
            data-testid="trade-convert-giveaway-button"
            @click="handleConvertToGiveaway"
          >
            나눔으로 전환
          </button>
        </div>
      </div>

      <UiTextArea
        v-model="body"
        label="설명"
        placeholder="구성품, 사용 상태와 직거래 조건을 알려주세요."
        :rows="5"
        required
        :disabled="submitting || deleting"
        :error="fieldErrors.body"
        :hint="`${bodyLength}/${MAX_TRADE_BODY_LENGTH}자`"
        data-testid="trade-body-input"
        @update:model-value="clearFieldError('body')"
      />

      <section class="wm-trade-write__field-group" aria-label="거래 지역 선택">
        <span class="wm-trade-write__field-label">거래 지역 *</span>
        <button
          type="button"
          class="wm-trade-write__region-trigger"
          :class="{
            'wm-trade-write__region-trigger--error': Boolean(fieldErrors.region_id),
            'wm-trade-write__region-trigger--placeholder': !regionLabel,
          }"
          :disabled="submitting || deleting"
          :aria-invalid="fieldErrors.region_id ? 'true' : 'false'"
          data-testid="trade-region-trigger"
          @click="regionPickerOpen = true"
        >
          <span>{{ regionLabel || '시군구 또는 동 단위로 거래 지역을 선택해 주세요' }}</span>
          <span class="wm-trade-write__region-caret" aria-hidden="true">변경</span>
        </button>
        <p
          v-if="fieldErrors.region_id"
          class="wm-trade-write__inline-error"
          role="alert"
          data-testid="trade-region-error"
        >
          {{ fieldErrors.region_id }}
        </p>
      </section>

      <UiTextField
        v-model="meetingPlace"
        label="희망 거래 장소 (선택)"
        placeholder="예: 마포역 2번 출구 앞"
        :disabled="submitting || deleting"
        :error="fieldErrors.meeting_place"
        hint="비워 두어도 등록할 수 있어요."
        data-testid="trade-meeting-place-input"
        @update:model-value="clearFieldError('meeting_place')"
      />

      <UiStickyActionBar aria-label="나눔·중고 저장 및 삭제 작업">
        <template v-if="isEditMode">
          <UiButton
            type="button"
            variant="outlined"
            tone="danger"
            size="large"
            class="wm-trade-write__sticky-secondary"
            :disabled="!canDeleteCurrentPost || submitting || deleting"
            data-testid="trade-write-delete-button"
            @click="handleOpenDeleteDialog"
          >
            삭제하기
          </UiButton>
          <UiButton
            type="submit"
            variant="solid"
            tone="brand"
            size="large"
            class="wm-trade-write__sticky-primary"
            :loading="submitting"
            loading-label="수정 중"
            :disabled="!canSubmitForm"
            data-testid="trade-write-submit-button"
          >
            수정 완료
          </UiButton>
        </template>
        <UiButton
          v-else
          type="submit"
          variant="solid"
          tone="brand"
          size="large"
          full-width
          :loading="submitting"
          loading-label="등록 중"
          :disabled="!canSubmitForm"
          data-testid="trade-write-submit-button"
        >
          등록하기
        </UiButton>
      </UiStickyActionBar>
    </form>

    <TradeRegionPickerSheet
      v-model:open="regionPickerOpen"
      :selected-region-id="regionId"
      :selected-region-label="regionLabel"
      @select="handleRegionSelected"
    />

    <UiDialog
      v-model:open="deleteDialogOpen"
      title="게시글을 삭제할까요?"
      description="삭제된 게시글은 다시 복구할 수 없으며, 기존 대화 참여자에게만 삭제 안내가 표시돼요."
      confirm-label="삭제하기"
      cancel-label="취소"
      confirm-tone="danger"
      :loading="deleting"
      loading-label="삭제 중"
      data-testid="trade-write-delete-dialog"
      @confirm="handleConfirmDelete"
    />

    <UiBottomSheet v-model:open="myPostsSheetOpen" title="내 최근 등록 글 확인" height="fixed">
      <div class="wm-my-posts-sheet" data-testid="trade-my-posts-sheet">
        <p class="wm-my-posts-sheet__desc">
          방금 작성한 글이 이미 등록되어 있는지 확인해 주세요. 등록되어 있다면 다시 등록하지 말고
          해당 글로 이동하면 됩니다.
        </p>

        <UiStateView
          v-if="myPostsLoading"
          state="loading"
          title="내 글 목록을 불러오는 중"
          :skeleton-count="3"
          compact
        />
        <UiStateView
          v-else-if="myPostsError"
          state="error"
          title="내 글 목록을 불러오지 못했어요"
          :description="myPostsError"
          action-label="다시 시도"
          compact
          @action="handleOpenMyPostsCheck"
        />
        <UiStateView
          v-else-if="myPosts.length === 0"
          state="empty"
          title="아직 등록된 내 글이 없어요"
          description="글이 등록되지 않은 것으로 보여요. 시트를 닫고 다시 등록하기를 눌러 주세요."
          compact
        />
        <ul v-else class="wm-my-posts-sheet__list" data-testid="trade-my-posts-list">
          <li v-for="item in myPosts" :key="item.id" class="wm-my-posts-sheet__item">
            <button
              type="button"
              class="wm-my-posts-sheet__card"
              :data-testid="`trade-my-post-item-${item.id}`"
              @click="handleGoToDetail(item.id)"
            >
              <div class="wm-my-posts-sheet__row">
                <UiBadge
                  :label="getTradeStatusBadge(item.status).label"
                  :tone="getTradeStatusBadge(item.status).tone"
                  :variant="getTradeStatusBadge(item.status).variant"
                  size="small"
                />
                <span class="wm-my-posts-sheet__time">{{
                  formatTradeTimestamp(item.created_at)
                }}</span>
              </div>
              <p class="wm-my-posts-sheet__title">{{ item.title }}</p>
              <p class="wm-my-posts-sheet__meta">
                {{ formatTradePrice(item.trade_type, item.price) }} ·
                {{ formatTradeRegion(item.region) }}
              </p>
            </button>
          </li>
        </ul>
      </div>
    </UiBottomSheet>
  </div>
</template>

<style scoped>
.wm-trade-write {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-trade-write__blocked {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-trade-write__blocked-actions {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-trade-write__form {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}

.wm-trade-write__header {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-trade-write__title {
  margin: 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-trade-write__subtitle {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-trade-write__banner {
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-trade-write__banner--error {
  background-color: var(--wm-color-error-surface);
  border: 1px solid var(--wm-color-error);
}

.wm-trade-write__banner--warning {
  background-color: var(--wm-color-brand-surface);
  border: 1px solid var(--wm-color-brand-accent);
}

.wm-trade-write__banner-title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-trade-write__banner-desc {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-trade-write__banner-actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--wm-space-2);
  margin-top: var(--wm-space-1);
}

.wm-trade-write__field-group {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-trade-write__field-label {
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-ink);
}

.wm-trade-write__type-chips {
  display: flex;
  align-items: center;
  gap: var(--wm-space-2);
}

.wm-trade-write__category-group {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-trade-write__category-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--wm-space-3);
}

.wm-trade-write__price-group {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-trade-write__zero-hint {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
  padding: var(--wm-space-2) var(--wm-space-3);
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-brand-surface);
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-ink);
}

.wm-trade-write__zero-hint-btn {
  flex-shrink: 0;
  min-height: 32px;
  padding: 0 var(--wm-space-2);
  border: 1px solid var(--wm-color-brand-secondary);
  border-radius: var(--wm-radius-sm);
  background-color: var(--wm-color-white);
  font-family: var(--wm-font-sans);
  font-size: var(--wm-text-caption-size);
  font-weight: 700;
  color: var(--wm-color-ink);
  cursor: pointer;
}

.wm-trade-write__region-trigger {
  min-height: 48px;
  padding: 0 var(--wm-space-4);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-white);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
  font-family: var(--wm-font-sans);
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  color: var(--wm-color-ink);
  text-align: left;
  cursor: pointer;
}

.wm-trade-write__region-trigger--placeholder {
  color: var(--wm-color-muted);
}

.wm-trade-write__region-trigger--error {
  border-color: var(--wm-color-error);
}

.wm-trade-write__region-trigger:disabled {
  background-color: var(--wm-color-gray);
  color: var(--wm-color-muted);
  cursor: not-allowed;
}

.wm-trade-write__region-trigger:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-trade-write__region-caret {
  flex-shrink: 0;
  font-size: var(--wm-text-label-size);
  font-weight: 600;
  color: var(--wm-color-sub);
}

.wm-trade-write__inline-error {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-error);
}

.wm-trade-write__sticky-secondary {
  flex: 1 1 0;
}

.wm-trade-write__sticky-primary {
  flex: 2 1 0;
}

.wm-my-posts-sheet {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-my-posts-sheet__desc {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-my-posts-sheet__list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-my-posts-sheet__card {
  width: 100%;
  padding: var(--wm-space-3);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-white);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
  text-align: left;
  cursor: pointer;
}

.wm-my-posts-sheet__row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-my-posts-sheet__time {
  font-size: var(--wm-text-caption-size);
  color: var(--wm-color-muted);
}

.wm-my-posts-sheet__title {
  margin: 0;
  font-size: var(--wm-text-body-size);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-my-posts-sheet__meta {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  color: var(--wm-color-sub);
}
</style>
