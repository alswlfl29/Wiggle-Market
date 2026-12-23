<script setup lang="ts">
import { computed, nextTick, onMounted, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { UiButton, UiStateView, UiStickyActionBar, UiTopNavigation } from '../components/ui';
import BasicSaleStep from '../features/sellerProducts/components/BasicSaleStep.vue';
import CategorySelectStep from '../features/sellerProducts/components/CategorySelectStep.vue';
import CertificationInputStep from '../features/sellerProducts/components/CertificationInputStep.vue';
import CertificationResultView from '../features/sellerProducts/components/CertificationResultView.vue';
import DeliveryContactStep from '../features/sellerProducts/components/DeliveryContactStep.vue';
import ProductDescriptionStep from '../features/sellerProducts/components/ProductDescriptionStep.vue';
import ProductDetailsStep from '../features/sellerProducts/components/ProductDetailsStep.vue';
import ProductImagesStep from '../features/sellerProducts/components/ProductImagesStep.vue';
import ProductMobilePreview from '../features/sellerProducts/components/ProductMobilePreview.vue';
import ProductNoticeStep from '../features/sellerProducts/components/ProductNoticeStep.vue';
import RegistrationCompleteView from '../features/sellerProducts/components/RegistrationCompleteView.vue';
import RegistrationReviewStep from '../features/sellerProducts/components/RegistrationReviewStep.vue';
import RegistrationStepHeader from '../features/sellerProducts/components/RegistrationStepHeader.vue';
import { useProductRegistrationForm } from '../features/sellerProducts/composables/useProductRegistrationForm';
import { classifyAssessmentOutcome } from '../features/sellerProducts/utils/certificationCheck';
import { useUnsavedChangesGuard } from '../lib/navigation';

const route = useRoute();
const router = useRouter();

const {
  mode,
  editLoading,
  editLoadError,
  editBlockedReason,
  editAuthError,
  editVersions,
  currentStepIndex,
  currentStep,
  totalSteps,
  categories,
  categoriesLoading,
  categoriesError,
  policy,
  policyLoading,
  policyError,
  policyReadiness,
  policyReconcileNotice,
  selectedCategoryPath,
  canProceedCategoryStep,
  draft,
  basicErrors,
  imagesError,
  imagesUploading,
  descriptionError,
  bodyImageUploading,
  descriptionPreviewOpen,
  productErrors,
  certificationErrors,
  noticeErrors,
  deliveryErrors,
  stepBannerError,
  sellerCustomerPhone,
  sellerDisplayName,
  sellerProfileLoading,
  sellerProfileError,
  certificationSubView,
  reviewSubView,
  checkAssessment,
  checkLoading,
  checkRequestError,
  checkInvalidatedNotice,
  canProceedCertificationStep,
  stepReadinessList,
  canSubmitRegistration,
  submitting,
  submitError,
  savedSale,
  responseCheckLoading,
  responseCheckMatches,
  responseCheckError,
  loadCategories,
  loadSellerProfile,
  initializeEditMode,
  reloadEditSale,
  selectCategory,
  updateBasicField,
  uploadGalleryFiles,
  setRepresentativeGalleryImage,
  moveGalleryImage,
  removeGalleryImage,
  updateDescriptionDoc,
  uploadBodyImage,
  openDescriptionPreview,
  closeDescriptionPreview,
  getDynamicFieldValue,
  updateDynamicField,
  updateCertificationField,
  updateCertificationModelField,
  openCertificationInput,
  openCertificationResult,
  runProductCheck,
  updateDeliveryFeeType,
  updateDeliveryField,
  openDeliveryStep,
  openReviewSummary,
  openReviewPreview,
  backToReviewSummary,
  submitRegistration,
  checkMySalesAfterUncertainResponse,
  goNext,
  goPrevious,
  goToStep,
} = useProductRegistrationForm();

const routeSaleId = computed(() => {
  const raw = route.params.saleId;
  return typeof raw === 'string' && raw.length > 0 ? raw : null;
});

const safeReturnPath = computed(() => {
  const raw = route.query.return_to;
  if (typeof raw === 'string' && raw.startsWith('/seller') && !raw.startsWith('//')) {
    return raw;
  }
  return '/seller';
});

const isEditBlockedState = computed(
  () =>
    mode.value === 'edit' &&
    (editLoading.value ||
      Boolean(editAuthError.value) ||
      Boolean(editBlockedReason.value) ||
      Boolean(editLoadError.value)),
);

const isFirstStep = computed(() => currentStepIndex.value === 0);
const isReviewStep = computed(() => currentStep.value.id === 'review');
const isDeliverySubView = computed(() => isReviewStep.value && reviewSubView.value === 'delivery');
const isSummarySubView = computed(() => isReviewStep.value && reviewSubView.value === 'summary');
const isFinalPreviewSubView = computed(
  () => isReviewStep.value && reviewSubView.value === 'preview',
);
const isCompleteSubView = computed(
  () => isReviewStep.value && reviewSubView.value === 'complete' && savedSale.value !== null,
);

const isFormDirty = computed(() => {
  if (isEditBlockedState.value || isCompleteSubView.value || submitting.value) {
    return false;
  }
  return Boolean(
    draft.categoryId ||
    draft.basic.name.trim() ||
    draft.basic.unitPrice.trim() ||
    draft.galleryImages.length > 0 ||
    currentStepIndex.value > 0,
  );
});

useUnsavedChangesGuard(isFormDirty, {
  shouldBypass: (to) => to.path === '/seller/login' || to.path === '/login',
});
const isDescriptionPreview = computed(
  () => currentStep.value.id === 'description' && descriptionPreviewOpen.value,
);
const isCertificationStep = computed(() => currentStep.value.id === 'certification');
const isCertificationResultView = computed(
  () => isCertificationStep.value && certificationSubView.value === 'result',
);

const certOutcome = computed(() =>
  isCertificationResultView.value
    ? classifyAssessmentOutcome(checkAssessment.value, checkRequestError.value)
    : null,
);

const showStepHeader = computed(
  () =>
    !isEditBlockedState.value &&
    !isCertificationResultView.value &&
    !isDescriptionPreview.value &&
    !isSummarySubView.value &&
    !isFinalPreviewSubView.value &&
    !isCompleteSubView.value,
);

const topNavTitle = computed(() => {
  if (isEditBlockedState.value) {
    return '상품 수정';
  }
  if (isDescriptionPreview.value) {
    return '상품 상세정보';
  }
  if (isCertificationResultView.value) {
    return certOutcome.value?.topTitle ?? '인증 조회 결과';
  }
  if (isDeliverySubView.value) {
    return '고객센터·배송비';
  }
  if (isSummarySubView.value) {
    return mode.value === 'edit' ? '수정 내용 확인' : '등록 내용 확인';
  }
  if (isFinalPreviewSubView.value) {
    return '등록 상품 미리보기';
  }
  if (isCompleteSubView.value) {
    return mode.value === 'edit' ? '상품 수정 완료' : '상품 등록 완료';
  }
  return currentStep.value.topTitle;
});

const primaryButtonLabel = computed(() => {
  if (isDescriptionPreview.value) {
    return '편집 화면으로 돌아가기';
  }
  if (isFinalPreviewSubView.value) {
    return '확인 화면으로 돌아가기';
  }
  if (isCompleteSubView.value) {
    return '상품 목록으로';
  }
  if (isDeliverySubView.value) {
    return '전체 입력내용 확인';
  }
  if (isSummarySubView.value) {
    return mode.value === 'edit' ? '상품 수정하기' : '상품 등록하기';
  }
  if (isCertificationStep.value) {
    if (isCertificationResultView.value) {
      return certOutcome.value?.bottomCtaLabel ?? '조회 결과 확인 필요';
    }
    return '공식 인증·리콜 정보 조회';
  }
  return currentStep.value.nextButtonLabel;
});

const isPrimaryLoading = computed(() => {
  if (currentStep.value.id === 'category') {
    return policyLoading.value;
  }
  if (currentStep.value.id === 'images') {
    return imagesUploading.value;
  }
  if (currentStep.value.id === 'description' && !isDescriptionPreview.value) {
    return bodyImageUploading.value;
  }
  if (isCertificationStep.value) {
    return checkLoading.value;
  }
  if (isSummarySubView.value) {
    return submitting.value;
  }
  return false;
});

const isPrimaryDisabled = computed(() => {
  if (isDescriptionPreview.value || isFinalPreviewSubView.value || isCompleteSubView.value) {
    return false;
  }
  if (isDeliverySubView.value) {
    return !policyReadiness.value.ready;
  }
  if (isSummarySubView.value) {
    return !canSubmitRegistration.value;
  }
  if (currentStep.value.id === 'category') {
    return !canProceedCategoryStep.value;
  }
  if (currentStep.value.id === 'images') {
    return !policyReadiness.value.ready || imagesUploading.value;
  }
  if (currentStep.value.id === 'description') {
    return !policyReadiness.value.ready || bodyImageUploading.value;
  }
  if (isCertificationStep.value) {
    if (isCertificationResultView.value) {
      return !canProceedCertificationStep.value;
    }
    return !policyReadiness.value.ready || checkLoading.value;
  }
  return !policyReadiness.value.ready;
});

const showPrevButton = computed(
  () =>
    !isEditBlockedState.value &&
    !isFirstStep.value &&
    !isCertificationResultView.value &&
    !isDescriptionPreview.value &&
    !isFinalPreviewSubView.value &&
    !isCompleteSubView.value,
);

function goSellerList() {
  void router.push(safeReturnPath.value);
}

function goSellerLogin() {
  void router.push({
    path: '/seller/login',
    query: { redirect: route.fullPath },
  });
}

function openSaleDetail(saleId: string) {
  void router.push(`/ticketing/${encodeURIComponent(saleId)}`);
}

function handleTopBack() {
  if (isEditBlockedState.value || isCompleteSubView.value) {
    goSellerList();
    return;
  }
  if (!goPrevious()) {
    goSellerList();
  }
}

function handleRetryPolicy() {
  if (draft.parentCategoryId && draft.categoryId) {
    void selectCategory(draft.parentCategoryId, draft.categoryId, { forceReload: true });
  }
}

function handlePrimaryAction() {
  if (isDescriptionPreview.value) {
    closeDescriptionPreview();
    return;
  }
  if (isFinalPreviewSubView.value) {
    backToReviewSummary();
    return;
  }
  if (isCompleteSubView.value) {
    goSellerList();
    return;
  }
  if (isDeliverySubView.value) {
    openReviewSummary();
    return;
  }
  if (isSummarySubView.value) {
    void submitRegistration();
    return;
  }
  if (isCertificationStep.value && !isCertificationResultView.value) {
    void runProductCheck();
    return;
  }
  goNext();
}

function initFromRoute() {
  if (routeSaleId.value) {
    void initializeEditMode(routeSaleId.value);
  } else {
    void loadCategories();
    void loadSellerProfile();
  }
}

watch([currentStepIndex, certificationSubView, reviewSubView, descriptionPreviewOpen], async () => {
  await nextTick();
  if (typeof window !== 'undefined' && typeof window.scrollTo === 'function') {
    window.scrollTo({ top: 0, left: 0, behavior: 'auto' });
  }
});

onMounted(() => {
  initFromRoute();
});

watch(routeSaleId, (next, prev) => {
  if (next !== prev) {
    initFromRoute();
  }
});
</script>

<template>
  <div class="wm-seller-product-create">
    <div class="wm-seller-product-create__top">
      <UiTopNavigation
        :title="topNavTitle"
        :show-back="true"
        back-label="이전 단계로 이동"
        @back="handleTopBack"
      />
    </div>

    <div class="wm-seller-product-create__body">
      <template v-if="isEditBlockedState">
        <UiStateView
          v-if="editLoading"
          state="loading"
          title="기존 상품 정보를 불러오고 있어요"
          description="판매 시작 전 여부와 품목 정책을 함께 확인하고 있어요."
        />
        <UiStateView
          v-else-if="editAuthError === 'unauthenticated'"
          state="error"
          title="판매업체 로그인이 필요해요"
          description="판매업체 계정으로 로그인한 뒤 본인 상품을 수정할 수 있어요."
          action-label="판매업체 로그인"
          @action="goSellerLogin"
        />
        <UiStateView
          v-else-if="editAuthError === 'forbidden'"
          state="forbidden"
          title="수정 권한이 없어요"
          description="본인이 등록한 판매업체 상품만 수정할 수 있어요."
          action-label="내 상품 목록으로"
          @action="goSellerList"
        />
        <UiStateView
          v-else-if="editBlockedReason"
          state="forbidden"
          title="수정할 수 없는 판매글이에요"
          :description="editBlockedReason"
          action-label="내 상품 목록으로"
          data-testid="edit-blocked-state"
          @action="goSellerList"
        />
        <UiStateView
          v-else-if="editLoadError"
          state="error"
          title="상품 정보를 불러오지 못했어요"
          :description="editLoadError"
          action-label="다시 시도"
          @action="reloadEditSale"
        />
      </template>

      <template v-else>
        <RegistrationStepHeader
          v-if="showStepHeader"
          :step-number="currentStep.stepNumber"
          :total-steps="totalSteps"
          :progress-label="currentStep.progressLabel"
        />

        <div
          v-if="stepBannerError"
          class="wm-seller-product-create__banner"
          role="alert"
          data-testid="step-banner-error"
        >
          {{ stepBannerError }}
        </div>

        <CategorySelectStep
          v-if="currentStep.id === 'category'"
          :categories="categories"
          :categories-loading="categoriesLoading"
          :categories-error="categoriesError"
          :selected-category-id="draft.categoryId"
          :policy="policy"
          :policy-loading="policyLoading"
          :policy-error="policyError"
          :policy-ready="policyReadiness.ready"
          :policy-block-reason="policyReadiness.reason"
          :reconcile-notice="policyReconcileNotice"
          @select="(parentId, categoryId) => selectCategory(parentId, categoryId)"
          @retry-categories="loadCategories"
          @retry-policy="handleRetryPolicy"
        />

        <BasicSaleStep
          v-else-if="currentStep.id === 'basic'"
          :basic="draft.basic"
          :errors="basicErrors"
          :selected-category-label="selectedCategoryPath?.fullLabel ?? null"
          @update-field="updateBasicField"
        />

        <ProductImagesStep
          v-else-if="currentStep.id === 'images'"
          :images="draft.galleryImages"
          :uploading="imagesUploading"
          :error="imagesError"
          @upload-files="uploadGalleryFiles"
          @set-representative="setRepresentativeGalleryImage"
          @move-image="moveGalleryImage"
          @remove-image="removeGalleryImage"
        />

        <template v-else-if="currentStep.id === 'description'">
          <ProductMobilePreview
            v-if="isDescriptionPreview"
            :draft="draft"
            :selected-category-label="selectedCategoryPath?.fullLabel ?? null"
            :seller-display-name="sellerDisplayName"
          />

          <ProductDescriptionStep
            v-else
            :doc="draft.descriptionDoc"
            :gallery-count="draft.galleryImages.length"
            :uploading-body-image="bodyImageUploading"
            :error="descriptionError"
            :upload-body-image="uploadBodyImage"
            @update-doc="updateDescriptionDoc"
            @open-preview="openDescriptionPreview"
          />
        </template>

        <ProductDetailsStep
          v-else-if="currentStep.id === 'details'"
          :policy="policy"
          :errors="productErrors"
          :get-field-value="(field) => getDynamicFieldValue(field, 'product')"
          @update-field="(field, value) => updateDynamicField(field, 'product', value)"
          @go-to-category="goToStep('category')"
        />

        <template v-else-if="currentStep.id === 'certification'">
          <CertificationResultView
            v-if="isCertificationResultView"
            :assessment="checkAssessment"
            :request-error="checkRequestError"
            :loading="checkLoading"
            :selected-category-label="selectedCategoryPath?.fullLabel ?? null"
            :draft="draft"
            @retry="runProductCheck"
            @edit-certification="openCertificationInput"
            @edit-details="goToStep('details')"
          />

          <CertificationInputStep
            v-else
            :policy="policy"
            :draft="draft"
            :errors="certificationErrors"
            :selected-category-label="selectedCategoryPath?.fullLabel ?? null"
            :loading="checkLoading"
            :invalidated-notice="checkInvalidatedNotice"
            :last-assessment="checkAssessment"
            :last-request-error="checkRequestError"
            @update-certification="updateCertificationField"
            @update-model-field="updateCertificationModelField"
            @go-to-details="goToStep('details')"
            @view-last-result="openCertificationResult"
          />
        </template>

        <ProductNoticeStep
          v-else-if="currentStep.id === 'notice'"
          :policy="policy"
          :errors="noticeErrors"
          :get-field-value="(field) => getDynamicFieldValue(field, 'notice')"
          @update-field="(field, value) => updateDynamicField(field, 'notice', value)"
          @go-to-category="goToStep('category')"
        />

        <template v-else>
          <RegistrationCompleteView
            v-if="isCompleteSubView && savedSale"
            :mode="mode"
            :saved-sale="savedSale"
            @view-detail="openSaleDetail"
          />

          <ProductMobilePreview
            v-else-if="isFinalPreviewSubView"
            :draft="draft"
            :selected-category-label="selectedCategoryPath?.fullLabel ?? null"
            :seller-display-name="sellerDisplayName"
            :show-sale-logistics="true"
          />

          <RegistrationReviewStep
            v-else-if="isSummarySubView"
            :mode="mode"
            :draft="draft"
            :selected-category-label="selectedCategoryPath?.fullLabel ?? null"
            :seller-customer-phone="sellerCustomerPhone"
            :step-readiness-list="stepReadinessList"
            :check-assessment="checkAssessment"
            :submit-error="submitError"
            :submitting="submitting"
            :response-check-loading="responseCheckLoading"
            :response-check-matches="responseCheckMatches"
            :response-check-error="responseCheckError"
            :edit-versions="editVersions"
            @edit-step="goToStep"
            @edit-delivery="openDeliveryStep"
            @open-preview="openReviewPreview"
            @reload-edit="reloadEditSale"
            @check-my-sales="checkMySalesAfterUncertainResponse"
            @go-seller-list="goSellerList"
            @go-seller-login="goSellerLogin"
            @open-sale-detail="openSaleDetail"
          />

          <DeliveryContactStep
            v-else
            :delivery="draft.delivery"
            :errors="deliveryErrors"
            :product-name="draft.basic.name"
            :unit-price-raw="draft.basic.unitPrice"
            :seller-customer-phone="sellerCustomerPhone"
            :seller-display-name="sellerDisplayName"
            :seller-profile-loading="sellerProfileLoading"
            :seller-profile-error="sellerProfileError"
            @update-fee-type="updateDeliveryFeeType"
            @update-field="updateDeliveryField"
            @retry-seller-profile="loadSellerProfile"
          />
        </template>
      </template>
    </div>

    <UiStickyActionBar v-if="!isEditBlockedState" :with-bottom-nav="false">
      <div class="wm-seller-product-create__actions">
        <UiButton
          v-if="showPrevButton"
          type="button"
          variant="outlined"
          tone="neutral"
          size="large"
          :disabled="submitting"
          data-testid="step-prev-button"
          @click="goPrevious"
        >
          이전
        </UiButton>
        <UiButton
          type="button"
          variant="solid"
          tone="brand"
          size="large"
          full-width
          :loading="isPrimaryLoading"
          :disabled="isPrimaryDisabled"
          data-testid="step-next-button"
          @click="handlePrimaryAction"
        >
          {{ primaryButtonLabel }}
        </UiButton>
      </div>
    </UiStickyActionBar>
  </div>
</template>

<style scoped>
.wm-seller-product-create {
  display: flex;
  flex-direction: column;
}

.wm-seller-product-create__top {
  margin: calc(var(--wm-space-4) * -1) calc(var(--wm-gutter) * -1) var(--wm-space-4);
}

@media (max-width: 359px) {
  .wm-seller-product-create__top {
    margin-left: calc(var(--wm-gutter-narrow) * -1);
    margin-right: calc(var(--wm-gutter-narrow) * -1);
  }
}

.wm-seller-product-create__body {
  display: flex;
  flex-direction: column;
}

.wm-seller-product-create__banner {
  margin-bottom: var(--wm-space-4);
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-error);
  background-color: var(--wm-color-error-surface);
  color: var(--wm-color-error);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
}

.wm-seller-product-create__actions {
  display: flex;
  align-items: center;
  gap: var(--wm-space-2);
  width: 100%;
}
</style>
