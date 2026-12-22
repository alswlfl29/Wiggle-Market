<script setup lang="ts">
import { computed } from 'vue';
import { UiBadge } from '../../../components/ui';
import ProductGallery from '../../ticketing/components/ProductGallery.vue';
import SafeDescriptionDoc from '../../ticketing/components/SafeDescriptionDoc.vue';
import type { SaleFileImage } from '../../ticketing/types';
import { formatKrw } from '../../ticketing/utils/formatters';
import type { ProductRegistrationDraft } from '../types';
import { formatSalePeriodShort, resolveEffectiveDeliveryFee } from '../utils/saleSubmission';

export interface ProductMobilePreviewProps {
  draft: ProductRegistrationDraft;
  selectedCategoryLabel: string | null;
  sellerDisplayName?: string | null;
  showSaleLogistics?: boolean;
}

const props = withDefaults(defineProps<ProductMobilePreviewProps>(), {
  sellerDisplayName: null,
  showSaleLogistics: false,
});

const productName = computed(() => props.draft.basic.name.trim() || '상품명 미입력');

const formattedPrice = computed(() => {
  const raw = props.draft.basic.unitPrice.trim();
  if (!raw) {
    return '가격 미입력';
  }
  const num = Number(raw);
  return Number.isFinite(num) ? formatKrw(num) : raw;
});

const formattedDeliveryFee = computed(() => {
  if (props.draft.delivery.deliveryFeeType === 'FREE') {
    return '무료배송 (0원 · 주문당 1회)';
  }
  const fee = resolveEffectiveDeliveryFee(props.draft.delivery);
  return fee !== null ? `${formatKrw(fee)} (주문당 1회)` : '미입력';
});

const formattedSalePeriod = computed(() =>
  formatSalePeriodShort(props.draft.basic.startsAt, props.draft.basic.endsAt),
);

const galleryForPreview = computed<SaleFileImage[]>(() =>
  props.draft.galleryImages.map((item) => ({
    id: item.id,
    purpose: item.purpose,
    mime_type: item.mime_type,
    byte_size: item.byte_size,
    content_url: item.content_url,
    created_at: item.created_at,
  })),
);

const summaryRows = computed(() =>
  [
    { label: '카테고리', value: props.selectedCategoryLabel },
    { label: '모델명', value: props.draft.productBase.model_name.trim() },
    { label: '브랜드', value: props.draft.productBase.brand.trim() },
    { label: '제조사', value: props.draft.productBase.manufacturer.trim() },
    { label: '제조일자', value: props.draft.productBase.manufactured_on.trim() },
  ].filter((row) => Boolean(row.value)),
);
</script>

<template>
  <section class="wm-mobile-preview" data-testid="product-mobile-preview">
    <div class="wm-mobile-preview__banner">
      <UiBadge tone="brand" size="small">모바일 미리보기</UiBadge>
      <p class="wm-mobile-preview__banner-text">
        실제 구매자 상세화면과 같은 안전 렌더러로 표시돼요. 편집 내용은 그대로 유지됩니다.
      </p>
    </div>

    <div class="wm-mobile-preview__frame">
      <ProductGallery
        :images="galleryForPreview"
        :fallback-image="galleryForPreview[0] ?? null"
        :product-name="productName"
      />

      <header class="wm-mobile-preview__summary">
        <div class="wm-mobile-preview__meta-row">
          <UiBadge tone="neutral" size="small">미리보기 · 판매 예정</UiBadge>
          <span v-if="sellerDisplayName" class="wm-mobile-preview__seller">
            {{ sellerDisplayName }}
          </span>
          <span v-if="selectedCategoryLabel" class="wm-mobile-preview__category">
            {{ selectedCategoryLabel }}
          </span>
        </div>
        <h2 class="wm-mobile-preview__title" data-testid="preview-product-name">
          {{ productName }}
        </h2>
        <p class="wm-mobile-preview__price" data-testid="preview-product-price">
          {{ formattedPrice }}
        </p>

        <dl
          v-if="showSaleLogistics"
          class="wm-mobile-preview__logistics"
          data-testid="preview-logistics-summary"
        >
          <div class="wm-mobile-preview__info-row">
            <dt>배송비</dt>
            <dd>{{ formattedDeliveryFee }}</dd>
          </div>
          <div class="wm-mobile-preview__info-row">
            <dt>출고 예정</dt>
            <dd>{{ draft.delivery.dispatchNotice.trim() || '미입력' }}</dd>
          </div>
          <div class="wm-mobile-preview__info-row">
            <dt>판매기간</dt>
            <dd>{{ formattedSalePeriod }}</dd>
          </div>
          <div class="wm-mobile-preview__info-row">
            <dt>구매 한도</dt>
            <dd>회원당 {{ draft.basic.perMemberLimit || '-' }}개</dd>
          </div>
        </dl>

        <div v-if="showSaleLogistics" class="wm-mobile-preview__stock-notice" role="note">
          <strong>주문 확인 후 재고를 확보해요</strong>
          <p>
            수량을 고르는 동안은 재고가 확보되지 않아요. 주문 확인 후 제한 시간 안에 결제해 주세요.
          </p>
        </div>
      </header>

      <div class="wm-mobile-preview__tabs" role="tablist" aria-label="상품 상세 탭 미리보기">
        <span
          class="wm-mobile-preview__tab wm-mobile-preview__tab--active"
          role="tab"
          aria-selected="true"
        >
          상세정보
        </span>
        <span class="wm-mobile-preview__tab" role="tab" aria-selected="false">Q&amp;A</span>
        <span class="wm-mobile-preview__tab" role="tab" aria-selected="false">인증정보</span>
      </div>

      <div class="wm-mobile-preview__doc" data-testid="preview-description-section">
        <SafeDescriptionDoc :doc="draft.descriptionDoc" />
      </div>

      <section v-if="summaryRows.length > 0" class="wm-mobile-preview__info-card">
        <h3 class="wm-mobile-preview__info-title">상품 주요 정보</h3>
        <dl class="wm-mobile-preview__info-list">
          <div v-for="row in summaryRows" :key="row.label" class="wm-mobile-preview__info-row">
            <dt>{{ row.label }}</dt>
            <dd>{{ row.value }}</dd>
          </div>
        </dl>
      </section>
    </div>
  </section>
</template>

<style scoped>
.wm-mobile-preview {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-mobile-preview__banner {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--wm-space-1);
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-brand-primary);
  background-color: var(--wm-color-brand-surface);
}

.wm-mobile-preview__banner-text {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-ink);
}

.wm-mobile-preview__frame {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
  padding: var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-white);
}

.wm-mobile-preview__summary {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-mobile-preview__meta-row {
  display: flex;
  align-items: center;
  gap: var(--wm-space-2);
  flex-wrap: wrap;
}

.wm-mobile-preview__seller {
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  font-weight: 600;
  color: var(--wm-color-ink);
}

.wm-mobile-preview__category {
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-mobile-preview__logistics {
  margin: var(--wm-space-2) 0 0;
  padding-top: var(--wm-space-3);
  border-top: 1px solid var(--wm-color-line);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-mobile-preview__stock-notice {
  margin-top: var(--wm-space-2);
  padding: var(--wm-space-3);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-soft);
  border: 1px solid var(--wm-color-line);
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
}

.wm-mobile-preview__stock-notice strong {
  color: var(--wm-color-ink);
}

.wm-mobile-preview__stock-notice p {
  margin: 0;
  color: var(--wm-color-sub);
}

.wm-mobile-preview__title {
  margin: 0;
  font-size: var(--wm-text-h2-size);
  line-height: var(--wm-text-h2-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-mobile-preview__price {
  margin: 0;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-mobile-preview__tabs {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  border-bottom: 1px solid var(--wm-color-line);
}

.wm-mobile-preview__tab {
  padding: var(--wm-space-3) 0;
  text-align: center;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-sub);
  border-bottom: 2px solid transparent;
}

.wm-mobile-preview__tab--active {
  color: var(--wm-color-ink);
  border-bottom-color: var(--wm-color-brand-primary);
}

.wm-mobile-preview__doc {
  padding-top: var(--wm-space-1);
}

.wm-mobile-preview__info-card {
  padding: var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-soft);
  border: 1px solid var(--wm-color-line);
}

.wm-mobile-preview__info-title {
  margin: 0 0 var(--wm-space-2);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-mobile-preview__info-list {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-mobile-preview__info-row {
  display: flex;
  justify-content: space-between;
  gap: var(--wm-space-3);
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
}

.wm-mobile-preview__info-row dt {
  color: var(--wm-color-sub);
}

.wm-mobile-preview__info-row dd {
  margin: 0;
  color: var(--wm-color-ink);
  font-weight: 600;
  text-align: right;
}
</style>
