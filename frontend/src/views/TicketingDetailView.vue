<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { UiBadge, UiButton, UiStateView, UiStickyActionBar } from '../components/ui';
import { suppressOverlayHistoryBack } from '../components/ui/overlay';
import {
  fetchSaleCertification,
  fetchSaleDetail,
  fetchSaleNotice,
} from '../features/ticketing/api/saleDetailApi';
import ProductGallery from '../features/ticketing/components/ProductGallery.vue';
import SafeDescriptionDoc from '../features/ticketing/components/SafeDescriptionDoc.vue';
import SaleCertificationPanel from '../features/ticketing/components/SaleCertificationPanel.vue';
import SaleNoticeSheet from '../features/ticketing/components/SaleNoticeSheet.vue';
import SaleQnaPanel from '../features/ticketing/components/SaleQnaPanel.vue';
import SaleQuantitySheet from '../features/ticketing/components/SaleQuantitySheet.vue';
import SaleStatusGuideSheet from '../features/ticketing/components/SaleStatusGuideSheet.vue';
import type {
  ActiveOrderReservationSession,
  SaleCertificationView,
  SaleDetail,
  SaleDetailTab,
  SaleNoticeView,
} from '../features/ticketing/types';
import {
  formatAttributeLabel,
  formatDeliveryFee,
  formatKrw,
  formatManufacturedDate,
  formatSalePeriod,
} from '../features/ticketing/utils/formatters';
import { getSaleStatusBadge, resolveSaleCta } from '../features/ticketing/utils/saleState';
import { isApiError } from '../types/apiError';

const VALID_TABS: readonly SaleDetailTab[] = ['detail', 'qna', 'certification'];

const TAB_ITEMS: readonly { key: SaleDetailTab; label: string }[] = [
  { key: 'detail', label: '상세정보' },
  { key: 'qna', label: 'Q&A' },
  { key: 'certification', label: '인증정보' },
];

const route = useRoute();
const router = useRouter();

const saleId = computed(() => String(route.params.id ?? ''));

const sale = ref<SaleDetail | null>(null);
const loading = ref(true);
const errorState = ref<{
  type: 'error' | 'empty';
  title: string;
  description: string;
} | null>(null);

const noticeOpen = ref(false);
const noticeData = ref<SaleNoticeView | null>(null);
const noticeLoading = ref(false);
const noticeError = ref<string | null>(null);

const certificationData = ref<SaleCertificationView | null>(null);
const certificationLoading = ref(false);
const certificationError = ref<string | null>(null);

const statusGuideOpen = ref(false);
const quantitySheetOpen = ref(false);

let detailAbort: AbortController | null = null;
let noticeAbort: AbortController | null = null;
let certAbort: AbortController | null = null;

function parseTabQuery(raw: unknown): SaleDetailTab {
  const value = Array.isArray(raw) ? raw[0] : raw;
  if (typeof value === 'string' && VALID_TABS.includes(value as SaleDetailTab)) {
    return value as SaleDetailTab;
  }
  return 'detail';
}

const activeTab = ref<SaleDetailTab>(parseTabQuery(route.query.tab));

watch(
  () => route.query.tab,
  (nextTab) => {
    const parsed = parseTabQuery(nextTab);
    if (parsed !== activeTab.value) {
      activeTab.value = parsed;
    }
  },
);

const statusBadge = computed(() =>
  sale.value ? getSaleStatusBadge(sale.value.display_status, sale.value.starts_at) : null,
);

const ctaState = computed(() => (sale.value ? resolveSaleCta(sale.value, route.fullPath) : null));

const hasPersonalLimit = computed(() =>
  Boolean(sale.value?.viewer && sale.value.viewer.remaining_limit !== null),
);

const qnaNoticeMessage = computed(() => {
  const raw = Array.isArray(route.query.qnaNotice)
    ? route.query.qnaNotice[0]
    : route.query.qnaNotice;
  if (raw === 'deleted') {
    return '문의를 삭제했어요.';
  }
  return null;
});

const productMajorSpecs = computed<{ label: string; value: string }[]>(() => {
  if (!sale.value) {
    return [];
  }
  const product = sale.value.product;
  const rows: { label: string; value: string }[] = [];

  if (product.model_name) {
    rows.push({ label: '모델명', value: product.model_name });
  }
  if (product.brand) {
    rows.push({ label: '브랜드', value: product.brand });
  }
  if (product.manufacturer) {
    rows.push({ label: '제조사', value: product.manufacturer });
  }
  if (product.seller_sku) {
    rows.push({ label: '품번', value: product.seller_sku });
  }
  if (product.manufactured_date) {
    rows.push({
      label: '제조일자',
      value: formatManufacturedDate(product.manufactured_date, product.manufacture_date_precision),
    });
  }
  if (product.attribute_values) {
    for (const [key, rawValue] of Object.entries(product.attribute_values)) {
      if (rawValue !== null && rawValue !== undefined && String(rawValue).trim() !== '') {
        rows.push({
          label: formatAttributeLabel(key),
          value: String(rawValue),
        });
      }
    }
  }
  return rows;
});

async function loadSaleDetail(background = false) {
  if (!saleId.value) {
    loading.value = false;
    errorState.value = {
      type: 'empty',
      title: '상품 정보를 찾을 수 없어요',
      description: '올바른 상품 경로인지 확인해 주세요.',
    };
    return;
  }

  detailAbort?.abort();
  detailAbort = new AbortController();
  if (!background || !sale.value) {
    loading.value = true;
  }
  errorState.value = null;

  try {
    sale.value = await fetchSaleDetail(saleId.value, detailAbort.signal);
    if (
      route.query.openQuantity === '1' &&
      sale.value &&
      resolveSaleCta(sale.value, route.fullPath).kind === 'BUY'
    ) {
      quantitySheetOpen.value = true;
      const nextQuery = { ...route.query };
      delete nextQuery.openQuantity;
      void router.replace({ query: nextQuery });
    }
  } catch (error) {
    if (isApiError(error) && error.isCanceled) {
      return;
    }
    if (background && sale.value) {
      return;
    }
    sale.value = null;
    if (isApiError(error) && (error.status === 404 || error.code === 'RESOURCE_NOT_FOUND')) {
      errorState.value = {
        type: 'empty',
        title: '상품을 찾을 수 없어요',
        description: '삭제되었거나 존재하지 않는 티켓팅 상품이에요.',
      };
    } else {
      errorState.value = {
        type: 'error',
        title: '상품 정보를 불러오지 못했어요',
        description:
          isApiError(error) && error.message
            ? error.message
            : '연결 상태를 확인한 뒤 다시 시도해 주세요.',
      };
    }
  } finally {
    loading.value = false;
  }
}

async function loadNotice(force = false) {
  if (!saleId.value || (!force && noticeData.value)) {
    return;
  }
  noticeAbort?.abort();
  noticeAbort = new AbortController();
  noticeLoading.value = true;
  noticeError.value = null;

  try {
    noticeData.value = await fetchSaleNotice(saleId.value, noticeAbort.signal);
  } catch (error) {
    if (isApiError(error) && error.isCanceled) {
      return;
    }
    noticeError.value =
      isApiError(error) && error.message ? error.message : '잠시 후 다시 시도해 주세요.';
  } finally {
    noticeLoading.value = false;
  }
}

async function loadCertification(force = false) {
  if (!saleId.value || (!force && certificationData.value)) {
    return;
  }
  certAbort?.abort();
  certAbort = new AbortController();
  certificationLoading.value = true;
  certificationError.value = null;

  try {
    certificationData.value = await fetchSaleCertification(saleId.value, certAbort.signal);
  } catch (error) {
    if (isApiError(error) && error.isCanceled) {
      return;
    }
    certificationError.value =
      isApiError(error) && error.message ? error.message : '잠시 후 다시 시도해 주세요.';
  } finally {
    certificationLoading.value = false;
  }
}

function selectTab(tab: SaleDetailTab) {
  activeTab.value = tab;
  if (route.query.tab !== tab) {
    void router.replace({
      query: { ...route.query, tab },
    });
  }
  if (tab === 'certification') {
    void loadCertification();
  }
}

function openNoticeSheet() {
  noticeOpen.value = true;
  void loadNotice();
}

function handlePrimaryCta() {
  if (!ctaState.value || ctaState.value.disabled || !ctaState.value.targetPath) {
    return;
  }
  if (ctaState.value.kind === 'BUY') {
    quantitySheetOpen.value = true;
    return;
  }
  void router.push(ctaState.value.targetPath);
}

function handleReserved(session: ActiveOrderReservationSession) {
  suppressOverlayHistoryBack();
  quantitySheetOpen.value = false;
  void router.push(`/ticketing/${encodeURIComponent(session.reservation.sale_id)}/order`);
}

function handleRequireLoginFromQuantity() {
  suppressOverlayHistoryBack();
  quantitySheetOpen.value = false;
  void router.push(`/login?redirect=${encodeURIComponent(route.fullPath)}`);
}

function goToLoginFromQna() {
  void router.push(`/login?redirect=${encodeURIComponent(route.fullPath)}`);
}

function goToCreateQuestion() {
  if (!saleId.value) {
    return;
  }
  void router.push(`/ticketing/${encodeURIComponent(saleId.value)}/questions/new`);
}

function goToQuestionDetail(questionId: string) {
  if (!saleId.value) {
    return;
  }
  void router.push(
    `/ticketing/${encodeURIComponent(saleId.value)}/questions/${encodeURIComponent(questionId)}`,
  );
}

function handleErrorPrimaryAction() {
  if (errorState.value?.type === 'empty') {
    void router.push('/ticketing');
    return;
  }
  void loadSaleDetail();
}

watch(
  saleId,
  () => {
    noticeOpen.value = false;
    quantitySheetOpen.value = false;
    noticeData.value = null;
    noticeError.value = null;
    certificationData.value = null;
    certificationError.value = null;
    void loadSaleDetail();
    if (activeTab.value === 'certification') {
      void loadCertification();
    }
  },
  { immediate: true },
);

watch(activeTab, (tab) => {
  if (
    tab === 'certification' &&
    sale.value &&
    !certificationData.value &&
    !certificationLoading.value
  ) {
    void loadCertification();
  }
});

onBeforeUnmount(() => {
  detailAbort?.abort();
  noticeAbort?.abort();
  certAbort?.abort();
});
</script>

<template>
  <div class="wm-sale-detail" data-testid="ticketing-detail-view">
    <UiStateView
      v-if="loading"
      state="loading"
      title="상품 정보를 불러오는 중"
      description="상품 상세와 판매 상태를 확인하고 있어요."
      :skeleton-count="3"
    />

    <UiStateView
      v-else-if="errorState"
      :state="errorState.type"
      :title="errorState.title"
      :description="errorState.description"
      :action-label="errorState.type === 'empty' ? '티켓팅 목록으로 이동' : '다시 시도'"
      :secondary-action-label="errorState.type === 'error' ? '티켓팅 목록으로 이동' : undefined"
      @action="handleErrorPrimaryAction"
      @secondary-action="router.push('/ticketing')"
    />

    <template v-else-if="sale">
      <!-- 갤러리 (최대 10장) -->
      <ProductGallery
        :images="sale.product.gallery"
        :fallback-image="sale.representative_image"
        :product-name="sale.title"
      />

      <!-- 상품 요약 -->
      <section class="wm-sale-summary" aria-labelledby="sale-title-heading">
        <div class="wm-sale-summary__status-row">
          <UiBadge
            v-if="statusBadge"
            :label="statusBadge.label"
            :tone="statusBadge.tone"
            :variant="statusBadge.variant"
            size="medium"
            data-testid="sale-status-badge"
          />
          <!-- <button
            type="button"
            class="wm-sale-summary__guide-btn"
            data-testid="open-status-guide"
            @click="statusGuideOpen = true"
          >
            판매 상태별 안내
          </button> -->
        </div>

        <p class="wm-sale-summary__seller" data-testid="sale-seller-name">
          {{ sale.seller.display_name }}
        </p>

        <h1 id="sale-title-heading" class="wm-sale-summary__title" data-testid="sale-title">
          {{ sale.title }}
        </h1>

        <p class="wm-sale-summary__price" data-testid="sale-price">
          {{ formatKrw(sale.unit_price) }}
        </p>
      </section>

      <!-- 진행 중/확인 중 주문 안내 배너 -->
      <section
        v-if="ctaState?.kind === 'CHECK_ORDER'"
        class="wm-sale-alert"
        role="status"
        data-testid="pending-order-banner"
      >
        <p class="wm-sale-alert__title">결제 확인 중인 주문이 있어요</p>
        <p class="wm-sale-alert__desc">
          {{ ctaState.helperText }}
        </p>
      </section>

      <!-- 배송·구매 안내 -->
      <section class="wm-sale-section" aria-labelledby="delivery-guide-heading">
        <h2 id="delivery-guide-heading" class="wm-sale-section__title">배송·구매 안내</h2>
        <dl class="wm-sale-dl">
          <div class="wm-sale-dl__row">
            <dt class="wm-sale-dl__term">배송비</dt>
            <dd class="wm-sale-dl__value">{{ formatDeliveryFee(sale.delivery_fee) }}</dd>
          </div>
          <div v-if="sale.dispatch_notice" class="wm-sale-dl__row">
            <dt class="wm-sale-dl__term">출고 예정</dt>
            <dd class="wm-sale-dl__value">{{ sale.dispatch_notice }}</dd>
          </div>
          <div class="wm-sale-dl__row">
            <dt class="wm-sale-dl__term">판매기간</dt>
            <dd class="wm-sale-dl__value">{{ formatSalePeriod(sale.starts_at, sale.ends_at) }}</dd>
          </div>
          <div class="wm-sale-dl__row">
            <dt class="wm-sale-dl__term">구매 한도</dt>
            <dd class="wm-sale-dl__value" data-testid="sale-purchase-limit">
              <span>회원당 {{ sale.per_member_limit }}개</span>
              <span
                v-if="hasPersonalLimit && sale.viewer"
                class="wm-sale-dl__sub"
                data-testid="viewer-remaining-limit"
              >
                {{
                  sale.viewer.remaining_limit && sale.viewer.remaining_limit > 0
                    ? `현재 ${sale.viewer.remaining_limit}개 가능`
                    : '현재 구매 가능 수량 없음 (한도 도달)'
                }}
              </span>
            </dd>
          </div>
        </dl>
      </section>

      <!-- 재고 선확보 안내 -->
      <section class="wm-sale-hold-notice" aria-label="재고 확보 안내">
        <h2 class="wm-sale-hold-notice__title">주문 확인 후 재고를 확보해요</h2>
        <p class="wm-sale-hold-notice__body">
          수량을 고르는 동안은 재고가 확보되지 않아요. 주문 확인 후 제한 시간 안에 결제해 주세요.
        </p>
      </section>

      <!-- 탭 메뉴 (상세정보 / Q&A / 인증정보) -->
      <nav class="wm-sale-tabs" role="tablist" aria-label="상품 상세 탭" data-testid="sale-tabs">
        <button
          v-for="tab in TAB_ITEMS"
          :id="`sale-tab-${tab.key}`"
          :key="tab.key"
          type="button"
          role="tab"
          class="wm-sale-tabs__item"
          :class="{ 'wm-sale-tabs__item--active': activeTab === tab.key }"
          :aria-selected="activeTab === tab.key ? 'true' : 'false'"
          :aria-controls="`sale-panel-${tab.key}`"
          :data-testid="`tab-${tab.key}`"
          @click="selectTab(tab.key)"
        >
          {{ tab.label }}
        </button>
      </nav>

      <!-- 상세정보 탭 (B01D) -->
      <section
        v-show="activeTab === 'detail'"
        id="sale-panel-detail"
        role="tabpanel"
        aria-labelledby="sale-tab-detail"
        class="wm-sale-tab-panel"
        data-testid="panel-detail"
      >
        <SafeDescriptionDoc :doc="sale.product.description_doc" />

        <section
          v-if="productMajorSpecs.length > 0"
          class="wm-sale-section wm-sale-section--border-top"
          aria-labelledby="major-specs-heading"
        >
          <h2 id="major-specs-heading" class="wm-sale-section__title">상품 주요 정보</h2>
          <dl class="wm-sale-dl">
            <div v-for="spec in productMajorSpecs" :key="spec.label" class="wm-sale-dl__row">
              <dt class="wm-sale-dl__term">{{ spec.label }}</dt>
              <dd class="wm-sale-dl__value">{{ spec.value }}</dd>
            </div>
          </dl>
        </section>

        <div class="wm-sale-notice-trigger" data-testid="detail-content-end">
          <UiButton
            variant="outlined"
            tone="neutral"
            full-width
            data-testid="open-notice-button"
            @click="openNoticeSheet"
          >
            상품정보제공고시 확인
          </UiButton>
        </div>
      </section>

      <!-- Q&A 탭 (B01Q / B01QG) -->
      <section
        v-show="activeTab === 'qna'"
        id="sale-panel-qna"
        role="tabpanel"
        aria-labelledby="sale-tab-qna"
        class="wm-sale-tab-panel"
        data-testid="panel-qna"
      >
        <SaleQnaPanel
          :sale-id="sale.id"
          :seller-name="sale.seller.display_name"
          :viewer="sale.viewer"
          :active="activeTab === 'qna'"
          :notice-message="qnaNoticeMessage"
          @require-login="goToLoginFromQna"
          @create-question="goToCreateQuestion"
          @select-question="goToQuestionDetail"
        />
      </section>

      <!-- 인증정보 탭 (B02) -->
      <section
        v-show="activeTab === 'certification'"
        id="sale-panel-certification"
        role="tabpanel"
        aria-labelledby="sale-tab-certification"
        class="wm-sale-tab-panel"
        data-testid="panel-certification"
      >
        <SaleCertificationPanel
          :certification="certificationData"
          :loading="certificationLoading"
          :error-message="certificationError"
          @retry="loadCertification(true)"
        />
      </section>

      <!-- 판매 상태별 안내 바텀시트 (B01S) -->
      <SaleStatusGuideSheet
        v-model:open="statusGuideOpen"
        :current-status="sale.display_status"
        :has-pending-order="ctaState?.kind === 'CHECK_ORDER'"
        :starts-at="sale.starts_at"
      />

      <!-- 상품정보제공고시 바텀시트 (P08) -->
      <SaleNoticeSheet
        v-model:open="noticeOpen"
        :product-title="sale.title"
        :notice="noticeData"
        :loading="noticeLoading"
        :error-message="noticeError"
        @retry="loadNotice(true)"
      />

      <!-- 구매 수량 선택·선확보 바텀시트 (B03) -->
      <SaleQuantitySheet
        v-model:open="quantitySheetOpen"
        :sale="sale"
        @reserved="handleReserved"
        @refresh-sale="loadSaleDetail(true)"
        @require-login="handleRequireLoginFromQuantity"
      />

      <!-- 하단 고정 구매/안내 CTA -->
      <UiStickyActionBar v-if="ctaState" aria-label="상품 구매 작업">
        <div class="wm-sale-cta-wrap">
          <p
            v-if="ctaState.helperText && ctaState.disabled"
            class="wm-sale-cta-helper"
            data-testid="cta-disabled-reason"
          >
            {{ ctaState.helperText }}
          </p>
          <UiButton
            :tone="ctaState.tone"
            variant="solid"
            size="large"
            full-width
            :disabled="ctaState.disabled"
            data-testid="sale-primary-cta"
            @click="handlePrimaryCta"
          >
            {{ ctaState.label }}
          </UiButton>
        </div>
      </UiStickyActionBar>
    </template>
  </div>
</template>

<style scoped>
.wm-sale-detail {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}

.wm-sale-summary {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-sale-summary__status-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-sale-summary__guide-btn {
  min-height: var(--wm-touch-min);
  padding: 0 var(--wm-space-2);
  border: 0;
  border-radius: var(--wm-radius-sm);
  background: transparent;
  color: var(--wm-color-sub);
  font-size: var(--wm-text-label-size);
  font-weight: 500;
  text-decoration: underline;
  cursor: pointer;
}

.wm-sale-summary__guide-btn:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-sale-summary__seller {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-sale-summary__title {
  margin: 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-sale-summary__price {
  margin: var(--wm-space-1) 0 0;
  font-size: var(--wm-text-display-size);
  line-height: var(--wm-text-display-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-sale-alert {
  padding: var(--wm-card-padding);
  border: 1px solid var(--wm-color-brand-primary);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-brand-surface);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-sale-alert__title {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-sale-alert__desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-sale-section {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-sale-section--border-top {
  padding-top: var(--wm-space-5);
  border-top: 1px solid var(--wm-color-line);
}

.wm-sale-section__title {
  margin: 0;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-sale-dl {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-sale-dl__row {
  display: grid;
  grid-template-columns: 92px minmax(0, 1fr);
  gap: var(--wm-space-3);
  align-items: start;
}

.wm-sale-dl__term {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-sale-dl__value {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-sale-dl__sub {
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-sale-hold-notice {
  padding-top: var(--wm-space-4);
  border-top: 1px solid var(--wm-color-line);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-sale-hold-notice__title {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-sale-hold-notice__body {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}

.wm-sale-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: var(--wm-space-2);
  padding-top: var(--wm-space-2);
}

.wm-sale-tabs__item {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  height: 32px;
  min-height: 32px;
  padding: 0 var(--wm-space-3);
  border: 1px solid transparent;
  border-radius: var(--wm-radius-sm);
  background-color: var(--wm-color-soft);
  color: var(--wm-color-ink);
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  font-weight: 600;
  white-space: nowrap;
  cursor: pointer;
  transition: background-color var(--wm-transition-fast);
}

.wm-sale-tabs__item:hover {
  background-color: var(--wm-color-line);
}

.wm-sale-tabs__item--active {
  background-color: var(--wm-color-brand-primary);
  color: var(--wm-color-brand-on-primary);
  font-weight: 700;
}

.wm-sale-tabs__item--active:hover {
  background-color: var(--wm-color-brand-secondary);
}

.wm-sale-tabs__item:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-sale-tab-panel {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}

.wm-sale-notice-trigger {
  padding-top: var(--wm-space-2);
}

.wm-sale-qna-card {
  padding: var(--wm-card-padding);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-soft);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-sale-qna-card__desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}

.wm-sale-cta-wrap {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-sale-cta-helper {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
  text-align: center;
  word-break: keep-all;
}
</style>
