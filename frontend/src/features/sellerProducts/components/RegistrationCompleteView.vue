<script setup lang="ts">
import { computed } from 'vue';
import { UiBadge, UiButton } from '../../../components/ui';
import type { RegistrationFormMode, SellerSaleRegistrationResponse } from '../types';
import { formatSaleDateTimeDisplay } from '../utils/saleSubmission';

export interface RegistrationCompleteViewProps {
  mode: RegistrationFormMode;
  savedSale: SellerSaleRegistrationResponse;
}

const props = defineProps<RegistrationCompleteViewProps>();

const emit = defineEmits<{
  viewDetail: [saleId: string];
}>();

const displayStatusLabel = computed(() => {
  switch (props.savedSale.display_status) {
    case 'SCHEDULED':
      return '판매 예정';
    case 'ON_SALE':
      return '판매 중';
    case 'SOLD_OUT':
      return '품절';
    case 'ENDED':
      return '판매 종료';
    case 'RESTRICTED':
      return '판매 제한';
    default:
      return props.savedSale.display_status;
  }
});

const formattedDeliveryFee = computed(() =>
  props.savedSale.delivery_fee === 0
    ? '무료배송 (0원)'
    : `${props.savedSale.delivery_fee.toLocaleString('ko-KR')}원 (주문당 1회)`,
);
</script>

<template>
  <section
    class="wm-complete-view"
    aria-label="상품 등록 완료 안내"
    data-testid="registration-complete-view"
  >
    <div class="wm-complete-view__hero">
      <span class="wm-complete-view__brand">꼬물장터</span>
      <h2 class="wm-complete-view__title" data-testid="complete-title">
        {{ mode === 'edit' ? '상품 정보가 수정됐어요' : '상품이 등록됐어요' }}
      </h2>
      <p class="wm-complete-view__desc">
        상품 목록에서 등록 내용을 확인하고 주문·Q&amp;A를 관리할 수 있어요.
      </p>
    </div>

    <div class="wm-complete-card">
      <div class="wm-complete-card__head">
        <span class="wm-complete-card__id" data-testid="complete-sale-id">
          판매글 #{{ savedSale.id }}
        </span>
        <UiBadge tone="brand" size="small">{{ displayStatusLabel }}</UiBadge>
      </div>

      <p class="wm-complete-card__name">{{ savedSale.title }}</p>

      <dl class="wm-complete-card__dl">
        <div class="wm-complete-card__row">
          <dt>판매가</dt>
          <dd>{{ savedSale.unit_price.toLocaleString('ko-KR') }}원</dd>
        </div>
        <div class="wm-complete-card__row">
          <dt>배송비</dt>
          <dd>{{ formattedDeliveryFee }}</dd>
        </div>
        <div class="wm-complete-card__row">
          <dt>판매 시작</dt>
          <dd>{{ formatSaleDateTimeDisplay(savedSale.starts_at) }}</dd>
        </div>
        <div class="wm-complete-card__row">
          <dt>판매 종료</dt>
          <dd>{{ formatSaleDateTimeDisplay(savedSale.ends_at) }}</dd>
        </div>
        <div class="wm-complete-card__row">
          <dt>버전 정보</dt>
          <dd>상품 v{{ savedSale.product_version }} / 판매 v{{ savedSale.sale_version }}</dd>
        </div>
      </dl>
    </div>

    <UiButton
      type="button"
      variant="outlined"
      tone="neutral"
      size="large"
      full-width
      data-testid="complete-view-detail-button"
      @click="emit('viewDetail', savedSale.id)"
    >
      등록 상품 상세 보기
    </UiButton>
  </section>
</template>

<style scoped>
.wm-complete-view {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
  padding-top: var(--wm-space-4);
}

.wm-complete-view__hero {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  gap: var(--wm-space-2);
}

.wm-complete-view__brand {
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 800;
  color: var(--wm-color-brand-secondary);
}

.wm-complete-view__title {
  margin: 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-complete-view__desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-complete-card {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
  padding: var(--wm-card-padding);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-soft);
}

.wm-complete-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-complete-card__id {
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-complete-card__name {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-complete-card__dl {
  margin: 0;
  padding-top: var(--wm-space-2);
  border-top: 1px solid var(--wm-color-line);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-complete-card__row {
  display: flex;
  justify-content: space-between;
  gap: var(--wm-space-3);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
}

.wm-complete-card__row dt {
  color: var(--wm-color-sub);
}

.wm-complete-card__row dd {
  margin: 0;
  color: var(--wm-color-ink);
  font-weight: 600;
  text-align: right;
}
</style>
