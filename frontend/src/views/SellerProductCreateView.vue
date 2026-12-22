<script setup lang="ts">
import { computed, onMounted } from 'vue';
import { useRouter } from 'vue-router';
import { UiButton, UiStickyActionBar, UiTopNavigation } from '../components/ui';
import BasicSaleStep from '../features/sellerProducts/components/BasicSaleStep.vue';
import CategorySelectStep from '../features/sellerProducts/components/CategorySelectStep.vue';
import CertificationInputStep from '../features/sellerProducts/components/CertificationInputStep.vue';
import CertificationResultView from '../features/sellerProducts/components/CertificationResultView.vue';
import ProductDescriptionStep from '../features/sellerProducts/components/ProductDescriptionStep.vue';
import ProductDetailsStep from '../features/sellerProducts/components/ProductDetailsStep.vue';
import ProductImagesStep from '../features/sellerProducts/components/ProductImagesStep.vue';
import ProductMobilePreview from '../features/sellerProducts/components/ProductMobilePreview.vue';
import ProductNoticeStep from '../features/sellerProducts/components/ProductNoticeStep.vue';
import RegistrationStepHeader from '../features/sellerProducts/components/RegistrationStepHeader.vue';
import UpcomingStepPlaceholder from '../features/sellerProducts/components/UpcomingStepPlaceholder.vue';
import { useProductRegistrationForm } from '../features/sellerProducts/composables/useProductRegistrationForm';
import { classifyAssessmentOutcome } from '../features/sellerProducts/utils/certificationCheck';

const router = useRouter();

const {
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
  stepBannerError,
  certificationSubView,
  checkAssessment,
  checkLoading,
  checkRequestError,
  checkInvalidatedNotice,
  canProceedCertificationStep,
  loadCategories,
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
  goNext,
  goPrevious,
  goToStep,
} = useProductRegistrationForm();

const isFirstStep = computed(() => currentStepIndex.value === 0);
const isLastStep = computed(() => currentStep.value.id === 'review');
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

const topNavTitle = computed(() => {
  if (isDescriptionPreview.value) {
    return '상품 상세정보';
  }
  if (isCertificationResultView.value) {
    return certOutcome.value?.topTitle ?? '인증 조회 결과';
  }
  return currentStep.value.topTitle;
});

const primaryButtonLabel = computed(() => {
  if (isDescriptionPreview.value) {
    return '편집 화면으로 돌아가기';
  }
  if (isLastStep.value) {
    return '최종 등록 (#153 연동 예정)';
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
  return false;
});

const isPrimaryDisabled = computed(() => {
  if (isDescriptionPreview.value) {
    return false;
  }
  if (isLastStep.value) {
    return true;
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

function handleTopBack() {
  if (!goPrevious()) {
    void router.push('/seller');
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
  if (isCertificationStep.value && !isCertificationResultView.value) {
    void runProductCheck();
    return;
  }
  goNext();
}

onMounted(() => {
  void loadCategories();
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
      <RegistrationStepHeader
        v-if="!isCertificationResultView && !isDescriptionPreview"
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

      <UpcomingStepPlaceholder
        v-else
        step-id="review"
        :policy="policy"
        :policy-ready="policyReadiness.ready"
        :policy-block-reason="policyReadiness.reason"
        :selected-category-label="selectedCategoryPath?.fullLabel ?? null"
        :draft="draft"
      />
    </div>

    <UiStickyActionBar :with-bottom-nav="false">
      <div class="wm-seller-product-create__actions">
        <UiButton
          v-if="!isFirstStep && !isCertificationResultView && !isDescriptionPreview"
          type="button"
          variant="outlined"
          tone="neutral"
          size="large"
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
