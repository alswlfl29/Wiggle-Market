<script setup lang="ts">
import { computed } from 'vue';
import { UiBadge, UiButton } from '../../../components/ui';
import type { SellerSale } from '../../seller/types';
import type {
  ProductCheckAssessment,
  ProductRegistrationDraft,
  RegistrationFormMode,
  RegistrationStepId,
  StepReadinessItem,
  SubmitErrorState,
} from '../types';
import { formatCertificationTypeLabel } from '../utils/certificationCheck';
import { inspectDescriptionDoc } from '../utils/descriptionDoc';
import { formatSaleDateTimeDisplay, resolveEffectiveDeliveryFee } from '../utils/saleSubmission';

export interface RegistrationReviewStepProps {
  mode: RegistrationFormMode;
  draft: ProductRegistrationDraft;
  selectedCategoryLabel: string | null;
  sellerCustomerPhone: string | null;
  stepReadinessList: StepReadinessItem[];
  checkAssessment: ProductCheckAssessment | null;
  submitError: SubmitErrorState | null;
  submitting: boolean;
  responseCheckLoading: boolean;
  responseCheckMatches: SellerSale[] | null;
  responseCheckError: string | null;
  editVersions: { productVersion: number; saleVersion: number } | null;
}

const props = defineProps<RegistrationReviewStepProps>();

const emit = defineEmits<{
  editStep: [stepId: RegistrationStepId];
  editDelivery: [];
  openPreview: [];
  reloadEdit: [];
  checkMySales: [];
  goSellerList: [];
  goSellerLogin: [];
  openSaleDetail: [saleId: string];
}>();

const missingSteps = computed(() => props.stepReadinessList.filter((item) => !item.complete));
const descriptionStats = computed(() => inspectDescriptionDoc(props.draft.descriptionDoc));
const representativeImage = computed(() => props.draft.galleryImages[0] ?? null);

const formattedUnitPrice = computed(() => {
  const raw = props.draft.basic.unitPrice.trim();
  if (!raw) {
    return '미입력';
  }
  const num = Number(raw);
  return Number.isFinite(num) ? `${num.toLocaleString('ko-KR')}원` : raw;
});

const formattedDeliveryFee = computed(() => {
  if (props.draft.delivery.deliveryFeeType === 'FREE') {
    return '무료배송 (0원 · 주문당 1회)';
  }
  const fee = resolveEffectiveDeliveryFee(props.draft.delivery);
  return fee !== null ? `${fee.toLocaleString('ko-KR')}원 (주문당 1회)` : '미입력';
});

const certSummaryText = computed(() => {
  const typeLabel = formatCertificationTypeLabel(props.draft.certification.certificationType);
  const number = props.draft.certification.certificationNumber.trim();
  return number ? `${typeLabel} · ${number}` : typeLabel;
});
</script>

<template>
  <section
    class="wm-review-step"
    aria-label="최종 등록 내용 확인"
    data-testid="registration-review-step"
  >
    <header class="wm-review-header">
      <h2 class="wm-review-header__title">
        {{ mode === 'edit' ? '수정 내용을 마지막으로 확인해 주세요' : '마지막으로 확인해 주세요' }}
      </h2>
      <p class="wm-review-header__desc">
        수정이 필요한 항목을 눌러 해당 단계로 이동할 수 있어요. 단계 이동이나 미리보기만으로는
        저장되지 않습니다.
      </p>
      <p
        v-if="mode === 'edit' && editVersions"
        class="wm-review-header__version"
        data-testid="edit-version-badge"
      >
        수정 대상 버전 · 상품 v{{ editVersions.productVersion }} / 판매 v{{
          editVersions.saleVersion
        }}
      </p>
    </header>

    <div
      v-if="submitError"
      class="wm-review-alert wm-review-alert--error"
      role="alert"
      data-testid="submit-error-card"
    >
      <div class="wm-review-alert__head">
        <UiBadge tone="error" size="small">
          {{ submitError.uncertainResponse ? '응답 확인 필요' : '저장 실패 · 입력 유지' }}
        </UiBadge>
        <h3 class="wm-review-alert__title">{{ submitError.title }}</h3>
      </div>
      <p class="wm-review-alert__desc">{{ submitError.message }}</p>

      <div class="wm-review-alert__actions">
        <UiButton
          v-if="submitError.recoveryAction === 'edit-step' && submitError.targetStepId"
          type="button"
          variant="outlined"
          tone="neutral"
          size="small"
          data-testid="submit-error-go-step"
          @click="
            submitError.targetStepId === 'review'
              ? emit('editDelivery')
              : emit('editStep', submitError.targetStepId)
          "
        >
          {{ submitError.targetStepLabel ?? '오류 단계' }}로 이동
        </UiButton>

        <UiButton
          v-if="submitError.recoveryAction === 'reload-edit'"
          type="button"
          variant="outlined"
          tone="neutral"
          size="small"
          data-testid="submit-error-reload-edit"
          @click="emit('reloadEdit')"
        >
          최신 정보 다시 불러오기
        </UiButton>

        <UiButton
          v-if="submitError.recoveryAction === 'check-my-sales'"
          type="button"
          variant="solid"
          tone="brand"
          size="small"
          :loading="responseCheckLoading"
          data-testid="check-my-sales-button"
          @click="emit('checkMySales')"
        >
          내 상품 목록에서 반영 여부 확인
        </UiButton>

        <UiButton
          v-if="
            submitError.recoveryAction === 'go-list' ||
            submitError.recoveryAction === 'check-my-sales'
          "
          type="button"
          variant="outlined"
          tone="neutral"
          size="small"
          data-testid="submit-error-go-list"
          @click="emit('goSellerList')"
        >
          내 상품 목록으로 이동
        </UiButton>

        <UiButton
          v-if="submitError.recoveryAction === 'go-login'"
          type="button"
          variant="solid"
          tone="brand"
          size="small"
          @click="emit('goSellerLogin')"
        >
          판매업체 로그인
        </UiButton>
      </div>

      <div
        v-if="responseCheckError"
        class="wm-review-check-result wm-review-check-result--error"
        data-testid="response-check-error"
      >
        {{ responseCheckError }}
      </div>
      <div
        v-else-if="responseCheckMatches !== null"
        class="wm-review-check-result"
        data-testid="response-check-result"
      >
        <p v-if="responseCheckMatches.length > 0" class="wm-review-check-result__title">
          본인 판매 목록에서 동일한 상품명의 판매글 {{ responseCheckMatches.length }}건을
          확인했어요. 중복 등록을 피하려면 아래 항목을 먼저 확인해 주세요.
        </p>
        <p v-else class="wm-review-check-result__title">
          본인 판매 목록에서 아직 반영된 판매글을 찾지 못했어요. 입력 내용을 확인한 뒤 다시 제출할
          수 있어요.
        </p>
        <ul v-if="responseCheckMatches.length > 0" class="wm-review-check-result__list">
          <li
            v-for="sale in responseCheckMatches"
            :key="sale.id"
            class="wm-review-check-result__item"
          >
            <span>#{{ sale.id }} · {{ sale.title }} ({{ sale.display_status }})</span>
            <UiButton
              type="button"
              variant="text"
              tone="neutral"
              size="small"
              @click="emit('openSaleDetail', sale.id)"
            >
              상세 보기
            </UiButton>
          </li>
        </ul>
      </div>
    </div>

    <div
      v-if="missingSteps.length > 0"
      class="wm-review-alert wm-review-alert--warn"
      role="alert"
      data-testid="missing-steps-banner"
    >
      <div class="wm-review-alert__head">
        <UiBadge tone="error" size="small">누락·확인 필요 {{ missingSteps.length }}건</UiBadge>
        <h3 class="wm-review-alert__title">아래 단계를 먼저 완료해 주세요</h3>
      </div>
      <ul class="wm-missing-list">
        <li
          v-for="item in missingSteps"
          :key="item.stepId"
          class="wm-missing-list__item"
          :data-testid="`missing-step-${item.stepId}`"
        >
          <div class="wm-missing-list__text">
            <strong>{{ item.stepNumber }}단계 {{ item.label }}</strong>
            <span>{{ item.errorMessage }}</span>
          </div>
          <UiButton
            type="button"
            variant="outlined"
            tone="neutral"
            size="small"
            :data-testid="`go-missing-step-${item.stepId}`"
            @click="item.stepId === 'review' ? emit('editDelivery') : emit('editStep', item.stepId)"
          >
            이동
          </UiButton>
        </li>
      </ul>
    </div>

    <div class="wm-review-hero" data-testid="review-product-summary">
      <img
        v-if="representativeImage"
        :src="representativeImage.content_url"
        :alt="draft.basic.name || '대표 이미지'"
        class="wm-review-hero__thumb"
      />
      <div v-else class="wm-review-hero__thumb wm-review-hero__thumb--empty">이미지 없음</div>

      <div class="wm-review-hero__info">
        <p class="wm-review-hero__category">{{ selectedCategoryLabel || '카테고리 미선택' }}</p>
        <h3 class="wm-review-hero__name">{{ draft.basic.name || '상품명 미입력' }}</h3>
        <p class="wm-review-hero__price">{{ formattedUnitPrice }}</p>
      </div>
    </div>

    <UiButton
      type="button"
      variant="outlined"
      tone="neutral"
      size="medium"
      full-width
      :disabled="submitting"
      data-testid="open-final-preview-button"
      @click="emit('openPreview')"
    >
      등록 상품 미리보기
    </UiButton>

    <div class="wm-review-section">
      <div class="wm-review-section__head">
        <h3 class="wm-review-section__title">판매 정보</h3>
        <UiButton
          type="button"
          variant="text"
          tone="neutral"
          size="small"
          data-testid="edit-section-basic"
          @click="emit('editStep', 'basic')"
        >
          기본정보 수정
        </UiButton>
      </div>
      <dl class="wm-review-dl">
        <div class="wm-review-dl__row">
          <dt>배송비</dt>
          <dd data-testid="review-delivery-fee">{{ formattedDeliveryFee }}</dd>
        </div>
        <div class="wm-review-dl__row">
          <dt>출고 예정 안내</dt>
          <dd data-testid="review-dispatch-notice">
            {{ draft.delivery.dispatchNotice || '미입력' }}
          </dd>
        </div>
        <div class="wm-review-dl__row">
          <dt>재고 / 구매 한도</dt>
          <dd>
            {{ draft.basic.supplyQuantity || '-' }}개 / 회원당
            {{ draft.basic.perMemberLimit || '-' }}개
          </dd>
        </div>
        <div class="wm-review-dl__row">
          <dt>판매 시작</dt>
          <dd>{{ formatSaleDateTimeDisplay(draft.basic.startsAt) }}</dd>
        </div>
        <div class="wm-review-dl__row">
          <dt>판매 종료</dt>
          <dd>{{ formatSaleDateTimeDisplay(draft.basic.endsAt) }}</dd>
        </div>
        <div class="wm-review-dl__row">
          <dt>고객센터 연락처</dt>
          <dd>{{ sellerCustomerPhone || '업체 정보 기준' }}</dd>
        </div>
      </dl>
      <div class="wm-review-section__sub-actions">
        <UiButton
          type="button"
          variant="text"
          tone="neutral"
          size="small"
          data-testid="edit-section-delivery"
          @click="emit('editDelivery')"
        >
          배송비·출고안내 수정
        </UiButton>
      </div>
    </div>

    <div class="wm-review-section">
      <div class="wm-review-section__head">
        <h3 class="wm-review-section__title">이미지 · 상세설명</h3>
        <div class="wm-review-section__links">
          <UiButton
            type="button"
            variant="text"
            tone="neutral"
            size="small"
            data-testid="edit-section-images"
            @click="emit('editStep', 'images')"
          >
            이미지 수정
          </UiButton>
          <UiButton
            type="button"
            variant="text"
            tone="neutral"
            size="small"
            data-testid="edit-section-description"
            @click="emit('editStep', 'description')"
          >
            상세설명 수정
          </UiButton>
        </div>
      </div>
      <dl class="wm-review-dl">
        <div class="wm-review-dl__row">
          <dt>상품 갤러리</dt>
          <dd>이미지 {{ draft.galleryImages.length }}장</dd>
        </div>
        <div class="wm-review-dl__row">
          <dt>상세설명</dt>
          <dd>
            본문 이미지 {{ descriptionStats.imageNodeCount }}개 ·
            {{ descriptionStats.hasMeaningfulContent ? '입력 완료' : '미입력' }}
          </dd>
        </div>
      </dl>
    </div>

    <div class="wm-review-section">
      <div class="wm-review-section__head">
        <h3 class="wm-review-section__title">주요정보 · 인증 · 고시</h3>
        <div class="wm-review-section__links">
          <UiButton
            type="button"
            variant="text"
            tone="neutral"
            size="small"
            data-testid="edit-section-details"
            @click="emit('editStep', 'details')"
          >
            주요정보
          </UiButton>
          <UiButton
            type="button"
            variant="text"
            tone="neutral"
            size="small"
            data-testid="edit-section-certification"
            @click="emit('editStep', 'certification')"
          >
            인증정보
          </UiButton>
          <UiButton
            type="button"
            variant="text"
            tone="neutral"
            size="small"
            data-testid="edit-section-notice"
            @click="emit('editStep', 'notice')"
          >
            고시정보
          </UiButton>
        </div>
      </div>
      <dl class="wm-review-dl">
        <div class="wm-review-dl__row">
          <dt>모델명</dt>
          <dd>{{ draft.productBase.model_name || '미입력' }}</dd>
        </div>
        <div class="wm-review-dl__row">
          <dt>인증정보</dt>
          <dd>{{ certSummaryText }}</dd>
        </div>
        <div class="wm-review-dl__row">
          <dt>사전 검사 상태</dt>
          <dd>
            <UiBadge
              :tone="checkAssessment?.registration_allowed ? 'positive' : 'neutral'"
              size="small"
            >
              {{
                checkAssessment?.registration_allowed
                  ? '사전 검사 통과 (최종 제출 시 재검사)'
                  : mode === 'edit'
                    ? '기존 인증 유지 (최종 제출 시 재검사)'
                    : '조회 필요'
              }}
            </UiBadge>
          </dd>
        </div>
      </dl>
    </div>

    <div class="wm-review-checklist" data-testid="step-readiness-checklist">
      <h3 class="wm-review-checklist__title">8단계 입력 상태</h3>
      <ul class="wm-review-checklist__list">
        <li v-for="item in stepReadinessList" :key="item.stepId" class="wm-review-checklist__item">
          <div class="wm-review-checklist__left">
            <UiBadge :tone="item.complete ? 'positive' : 'error'" size="small">
              {{ item.complete ? '완료' : '확인' }}
            </UiBadge>
            <span class="wm-review-checklist__name"> {{ item.stepNumber }}. {{ item.label }} </span>
          </div>
          <span class="wm-review-checklist__summary">{{ item.summary }}</span>
        </li>
      </ul>
    </div>
  </section>
</template>

<style scoped>
.wm-review-step {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-review-header {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-review-header__title {
  margin: 0;
  font-size: var(--wm-text-h2-size);
  line-height: var(--wm-text-h2-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-review-header__desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-review-header__version {
  margin: var(--wm-space-1) 0 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-review-alert {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  padding: var(--wm-card-padding);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-error);
  background-color: var(--wm-color-error-surface);
}

.wm-review-alert__head {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--wm-space-1);
}

.wm-review-alert__title {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-review-alert__desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
}

.wm-review-alert__actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--wm-space-2);
  margin-top: var(--wm-space-1);
}

.wm-review-check-result {
  margin-top: var(--wm-space-2);
  padding: var(--wm-space-3);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-white);
  border: 1px solid var(--wm-color-line);
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-ink);
}

.wm-review-check-result--error {
  color: var(--wm-color-error);
}

.wm-review-check-result__title {
  margin: 0;
  font-weight: 600;
}

.wm-review-check-result__list {
  margin: var(--wm-space-2) 0 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-review-check-result__item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-missing-list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-missing-list__item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-3);
  padding: var(--wm-space-2) var(--wm-space-3);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-white);
}

.wm-missing-list__text {
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
}

.wm-missing-list__text strong {
  color: var(--wm-color-ink);
}

.wm-missing-list__text span {
  color: var(--wm-color-error);
}

.wm-review-hero {
  display: flex;
  align-items: center;
  gap: var(--wm-space-3);
  padding: var(--wm-card-padding);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-white);
}

.wm-review-hero__thumb {
  width: 68px;
  height: 68px;
  border-radius: var(--wm-radius-card);
  object-fit: cover;
  flex-shrink: 0;
  background-color: var(--wm-color-gray);
}

.wm-review-hero__thumb--empty {
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: var(--wm-text-caption-size);
  color: var(--wm-color-muted);
}

.wm-review-hero__info {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.wm-review-hero__category {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-review-hero__name {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: break-word;
}

.wm-review-hero__price {
  margin: 0;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-review-section {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  padding: var(--wm-card-padding);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-soft);
}

.wm-review-section__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-review-section__title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-review-section__links {
  display: flex;
  align-items: center;
  gap: var(--wm-space-1);
  flex-wrap: wrap;
}

.wm-review-section__sub-actions {
  display: flex;
  justify-content: flex-end;
}

.wm-review-dl {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-review-dl__row {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  gap: var(--wm-space-3);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
}

.wm-review-dl__row dt {
  color: var(--wm-color-sub);
  flex-shrink: 0;
}

.wm-review-dl__row dd {
  margin: 0;
  color: var(--wm-color-ink);
  font-weight: 600;
  text-align: right;
  word-break: break-word;
}

.wm-review-checklist {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  padding: var(--wm-card-padding);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-white);
}

.wm-review-checklist__title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-review-checklist__list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-review-checklist__item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
}

.wm-review-checklist__left {
  display: flex;
  align-items: center;
  gap: var(--wm-space-2);
  flex-shrink: 0;
}

.wm-review-checklist__name {
  font-weight: 600;
  color: var(--wm-color-ink);
}

.wm-review-checklist__summary {
  color: var(--wm-color-sub);
  text-align: right;
  word-break: break-word;
}
</style>
