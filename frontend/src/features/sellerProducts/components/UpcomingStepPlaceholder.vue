<script setup lang="ts">
import { computed } from 'vue';
import { UiBadge } from '../../../components/ui';
import type { ProductRegistrationDraft, RegistrationPolicy, RegistrationStepId } from '../types';

export interface UpcomingStepPlaceholderProps {
  stepId: Extract<RegistrationStepId, 'images' | 'description' | 'review'>;
  policy: RegistrationPolicy | null;
  policyReady: boolean;
  policyBlockReason: string | null;
  selectedCategoryLabel: string | null;
  draft: ProductRegistrationDraft;
}

const props = defineProps<UpcomingStepPlaceholderProps>();

const formattedUnitPrice = computed(() => {
  const raw = props.draft.basic.unitPrice.trim();
  if (!raw) {
    return '미입력';
  }
  const num = Number(raw);
  return Number.isFinite(num) ? `${num.toLocaleString('ko-KR')}원` : raw;
});
</script>

<template>
  <section class="wm-upcoming-step" :data-step-id="stepId">
    <template v-if="stepId === 'images'">
      <div class="wm-upcoming-card">
        <UiBadge tone="neutral" size="small">후속 연동 예정 · #143</UiBadge>
        <h2 class="wm-upcoming-card__title">상품 이미지 업로드 단계</h2>
        <p class="wm-upcoming-card__desc">
          대표·추가 갤러리 이미지 업로드는 다음 작업(#143)에서 연결돼요. 앞 단계에서 입력한
          카테고리와 기본 판매정보는 그대로 유지됩니다.
        </p>
      </div>
    </template>

    <template v-else-if="stepId === 'description'">
      <div class="wm-upcoming-card">
        <UiBadge tone="neutral" size="small">후속 연동 예정 · #143</UiBadge>
        <h2 class="wm-upcoming-card__title">상세설명 작성 단계</h2>
        <p class="wm-upcoming-card__desc">
          Tiptap 상세설명 편집기와 모바일 미리보기는 다음 작업(#143)에서 연결돼요. 다음 버튼을 눌러
          5단계 상품 주요정보 동적 양식을 계속 작성할 수 있어요.
        </p>
      </div>
    </template>

    <template v-else>
      <div
        v-if="!policyReady"
        class="wm-upcoming-card wm-upcoming-card--blocked"
        role="alert"
        data-testid="review-policy-blocked"
      >
        <UiBadge tone="error" size="small">등록 차단</UiBadge>
        <h2 class="wm-upcoming-card__title">미검증 품목 정책으로 등록할 수 없어요</h2>
        <p class="wm-upcoming-card__desc">{{ policyBlockReason }}</p>
      </div>

      <div class="wm-upcoming-card">
        <UiBadge tone="neutral" size="small">최종 제출 연동 예정 · #153</UiBadge>
        <h2 class="wm-upcoming-card__title">작성 내용 요약</h2>
        <p class="wm-upcoming-card__desc">
          고객센터·배송비 입력과 최종 서버 통합 등록은 #153에서 연결돼요. 단계 이동만으로는 서버에
          상품이 등록되지 않습니다.
        </p>

        <dl class="wm-summary-list">
          <div class="wm-summary-list__row">
            <dt>선택 품목</dt>
            <dd>{{ selectedCategoryLabel || '미선택' }}</dd>
          </div>
          <div class="wm-summary-list__row">
            <dt>상품명</dt>
            <dd>{{ draft.basic.name || '미입력' }}</dd>
          </div>
          <div class="wm-summary-list__row">
            <dt>판매가</dt>
            <dd>{{ formattedUnitPrice }}</dd>
          </div>
          <div class="wm-summary-list__row">
            <dt>재고 / 1인 한도</dt>
            <dd>
              {{ draft.basic.supplyQuantity || '-' }}개 / {{ draft.basic.perMemberLimit || '-' }}개
            </dd>
          </div>
          <div class="wm-summary-list__row">
            <dt>모델명</dt>
            <dd>{{ draft.productBase.model_name || '미입력' }}</dd>
          </div>
          <div class="wm-summary-list__row">
            <dt>제조일자</dt>
            <dd>
              {{
                draft.productBase.manufactured_on
                  ? `${draft.productBase.manufactured_on} (${draft.manufactureDatePrecision ?? '-'})`
                  : '미입력'
              }}
            </dd>
          </div>
        </dl>
      </div>
    </template>
  </section>
</template>

<style scoped>
.wm-upcoming-step {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-upcoming-card {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--wm-space-2);
  padding: var(--wm-card-padding);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-soft);
}

.wm-upcoming-card--blocked {
  border-color: var(--wm-color-error);
  background-color: var(--wm-color-error-surface);
}

.wm-upcoming-card__title {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-upcoming-card__desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-summary-list {
  width: 100%;
  margin: var(--wm-space-2) 0 0;
  padding-top: var(--wm-space-3);
  border-top: 1px solid var(--wm-color-line);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-summary-list__row {
  display: flex;
  justify-content: space-between;
  gap: var(--wm-space-3);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
}

.wm-summary-list__row dt {
  color: var(--wm-color-sub);
  flex-shrink: 0;
}

.wm-summary-list__row dd {
  margin: 0;
  color: var(--wm-color-ink);
  font-weight: 600;
  text-align: right;
  word-break: break-word;
}
</style>
