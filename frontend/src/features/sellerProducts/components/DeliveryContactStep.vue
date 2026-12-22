<script setup lang="ts">
import { computed } from 'vue';
import { UiBadge, UiButton, UiChip, UiTextArea, UiTextField } from '../../../components/ui';
import type { DeliveryDraft, DeliveryFeeType, FieldErrorsMap } from '../types';
import { DISPATCH_NOTICE_MAX_LENGTH, resolveEffectiveDeliveryFee } from '../utils/saleSubmission';

export interface DeliveryContactStepProps {
  delivery: DeliveryDraft;
  errors: FieldErrorsMap;
  productName?: string;
  unitPriceRaw: string;
  sellerCustomerPhone: string | null;
  sellerDisplayName: string | null;
  sellerProfileLoading: boolean;
  sellerProfileError: string | null;
}

const props = withDefaults(defineProps<DeliveryContactStepProps>(), {
  productName: '',
});

const emit = defineEmits<{
  updateFeeType: [value: DeliveryFeeType];
  updateField: [key: 'deliveryFee' | 'dispatchNotice', value: string];
  retrySellerProfile: [];
}>();

const parsedUnitPrice = computed(() => {
  const trimmed = props.unitPriceRaw.trim();
  if (!trimmed) {
    return null;
  }
  const num = Number(trimmed);
  return Number.isFinite(num) && num >= 0 ? num : null;
});

const effectiveDeliveryFee = computed(() => resolveEffectiveDeliveryFee(props.delivery));

const totalGuideAmount = computed(() => {
  if (parsedUnitPrice.value === null) {
    return null;
  }
  return parsedUnitPrice.value + (effectiveDeliveryFee.value ?? 0);
});

const dispatchNoticeLength = computed(() => [...props.delivery.dispatchNotice.trim()].length);
</script>

<template>
  <section class="wm-delivery-step" aria-label="고객센터·배송비·출고 안내 입력">
    <div class="wm-delivery-card" data-testid="seller-contact-card">
      <div class="wm-delivery-card__head">
        <span class="wm-delivery-card__label">대표 / 고객센터 연락처</span>
        <UiBadge tone="neutral" size="small">업체 정보 연동</UiBadge>
      </div>

      <p v-if="sellerProfileLoading" class="wm-delivery-card__value wm-delivery-card__value--muted">
        등록된 업체 연락처를 불러오는 중이에요...
      </p>
      <div v-else-if="sellerProfileError" class="wm-delivery-card__error-row">
        <p class="wm-delivery-card__error">{{ sellerProfileError }}</p>
        <UiButton
          type="button"
          variant="outlined"
          tone="neutral"
          size="small"
          @click="emit('retrySellerProfile')"
        >
          다시 불러오기
        </UiButton>
      </div>
      <div v-else class="wm-delivery-card__contact">
        <p class="wm-delivery-card__value" data-testid="seller-customer-phone">
          {{ sellerCustomerPhone || '등록된 고객센터 연락처가 없어요' }}
        </p>
        <p v-if="sellerDisplayName" class="wm-delivery-card__sub">
          판매자 {{ sellerDisplayName }} · 상품 상세와 주문 화면에 업체 정보 연락처가 표시돼요.
        </p>
      </div>
    </div>

    <div class="wm-delivery-section">
      <div class="wm-delivery-section__head">
        <span class="wm-delivery-section__label">
          배송비 유형 <span class="wm-delivery-section__required" aria-hidden="true">*</span>
        </span>
        <span class="wm-delivery-section__hint">수량과 관계없이 주문당 1회 고정 부과</span>
      </div>

      <div class="wm-delivery-chips" role="group" aria-label="배송비 유형 선택">
        <UiChip
          label="유료배송"
          :selected="delivery.deliveryFeeType === 'PAID'"
          :show-checkmark="false"
          data-testid="delivery-type-paid"
          @click="emit('updateFeeType', 'PAID')"
        />
        <UiChip
          label="무료배송"
          :selected="delivery.deliveryFeeType === 'FREE'"
          :show-checkmark="false"
          data-testid="delivery-type-free"
          @click="emit('updateFeeType', 'FREE')"
        />
      </div>

      <UiTextField
        v-if="delivery.deliveryFeeType === 'PAID'"
        id="wm-sale-delivery-fee"
        :model-value="delivery.deliveryFee"
        type="number"
        inputmode="numeric"
        label="상품별 배송비 (원)"
        placeholder="예: 3000"
        hint="주문 1건당 1회만 고정 부과돼요. (1원 이상 10,000,000원 이하)"
        :error="errors.deliveryFee"
        required
        clearable
        data-testid="delivery-fee-input"
        @update:model-value="emit('updateField', 'deliveryFee', $event)"
      />
      <div v-else class="wm-delivery-free-box" data-testid="delivery-free-notice">
        <strong>무료배송 (0원)</strong>
        <p>구매자에게 배송비 0원으로 안내되며 주문 총액에 배송비가 추가되지 않아요.</p>
      </div>
    </div>

    <UiTextArea
      id="wm-sale-dispatch-notice"
      :model-value="delivery.dispatchNotice"
      label="출고 예정 안내"
      placeholder="예: 2026년 12월 14일 출고 예정 (평일 순차 출고)"
      :hint="`${dispatchNoticeLength} / ${DISPATCH_NOTICE_MAX_LENGTH.toLocaleString('ko-KR')}자`"
      :error="errors.dispatchNotice"
      :maxlength="DISPATCH_NOTICE_MAX_LENGTH"
      :rows="3"
      required
      data-testid="dispatch-notice-input"
      @update:model-value="emit('updateField', 'dispatchNotice', $event)"
    />

    <div class="wm-delivery-guide" data-testid="buyer-price-guide">
      <div class="wm-delivery-guide__head">
        <span class="wm-delivery-guide__title">구매자에게 이렇게 안내돼요</span>
        <UiBadge tone="brand" size="small">배송비 1회 고정</UiBadge>
      </div>
      <p v-if="productName.trim()" class="wm-delivery-guide__product">
        {{ productName.trim() }}
      </p>
      <p class="wm-delivery-guide__formula">
        상품 가격
        <strong>{{
          parsedUnitPrice !== null ? `${parsedUnitPrice.toLocaleString('ko-KR')}원` : '미입력'
        }}</strong>
        + 배송비
        <strong>{{
          delivery.deliveryFeeType === 'FREE'
            ? '무료 (0원)'
            : effectiveDeliveryFee !== null
              ? `${effectiveDeliveryFee.toLocaleString('ko-KR')}원`
              : '미입력'
        }}</strong>
        <span class="wm-delivery-guide__once">(주문당 1회)</span>
      </p>
      <p class="wm-delivery-guide__total" data-testid="buyer-price-guide-total">
        1개 구매 시 총
        <strong>{{
          totalGuideAmount !== null ? `${totalGuideAmount.toLocaleString('ko-KR')}원` : '-'
        }}</strong>
      </p>
      <p class="wm-delivery-guide__note">
        여러 개를 주문해도 배송비는 1회만 부과되며, 판매가와 배송비가 모두 0원이면 결제창 없이
        주문이 확정돼요.
      </p>
    </div>

    <div class="wm-delivery-demo-notice" role="note">
      <strong class="wm-delivery-demo-notice__title">배송 안내</strong>
      <p class="wm-delivery-demo-notice__desc">
        이 서비스는 시연용으로 실제 배송·배송조회·정산은 진행하지 않아요.
      </p>
    </div>
  </section>
</template>

<style scoped>
.wm-delivery-step {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}

.wm-delivery-card {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  padding: var(--wm-card-padding);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-soft);
}

.wm-delivery-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-delivery-card__label {
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-delivery-card__contact {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-delivery-card__value {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 600;
  color: var(--wm-color-ink);
}

.wm-delivery-card__value--muted {
  color: var(--wm-color-sub);
  font-weight: 500;
}

.wm-delivery-card__sub {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-delivery-card__error-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
  flex-wrap: wrap;
}

.wm-delivery-card__error {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-error);
}

.wm-delivery-section {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-delivery-section__head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: var(--wm-space-2);
  flex-wrap: wrap;
}

.wm-delivery-section__label {
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-delivery-section__required {
  color: var(--wm-color-error);
}

.wm-delivery-section__hint {
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-delivery-chips {
  display: flex;
  gap: var(--wm-space-2);
}

.wm-delivery-free-box {
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-gray);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-delivery-free-box strong {
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
}

.wm-delivery-free-box p {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-delivery-guide {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  padding: var(--wm-card-padding);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-brand-primary);
  background-color: var(--wm-color-brand-surface);
}

.wm-delivery-guide__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-delivery-guide__title {
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-delivery-guide__product {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-ink);
}

.wm-delivery-guide__formula {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
}

.wm-delivery-guide__once {
  color: var(--wm-color-sub);
  font-size: var(--wm-text-caption-size);
}

.wm-delivery-guide__total {
  margin: 0;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  color: var(--wm-color-ink);
}

.wm-delivery-guide__note {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-delivery-demo-notice {
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-soft);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-delivery-demo-notice__title {
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
}

.wm-delivery-demo-notice__desc {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}
</style>
