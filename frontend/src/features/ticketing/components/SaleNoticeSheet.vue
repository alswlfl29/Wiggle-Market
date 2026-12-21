<script setup lang="ts">
import { computed } from 'vue';
import { UiBottomSheet, UiButton, UiStateView } from '../../../components/ui';
import type { SaleNoticeView } from '../types';
import { formatNoticeGroupName } from '../utils/formatters';

const props = defineProps<{
  open: boolean;
  productTitle: string;
  notice: SaleNoticeView | null;
  loading: boolean;
  errorMessage: string | null;
}>();

const emit = defineEmits<{
  'update:open': [value: boolean];
  retry: [];
}>();

const noticeGroupLabel = computed(() =>
  formatNoticeGroupName(props.notice?.notice_group_code, props.notice?.notice_group_name),
);

function close() {
  emit('update:open', false);
}
</script>

<template>
  <UiBottomSheet
    :open="open"
    title="상품정보제공고시"
    height="full"
    @update:open="emit('update:open', $event)"
  >
    <div class="wm-notice-sheet" data-testid="sale-notice-sheet">
      <div class="wm-notice-sheet__header">
        <h3 class="wm-notice-sheet__product">{{ productTitle }}</h3>
        <p v-if="notice" class="wm-notice-sheet__group">{{ noticeGroupLabel }}</p>
      </div>

      <UiStateView
        v-if="loading"
        state="loading"
        compact
        title="상품정보제공고시를 불러오는 중"
        description="품목별 고시 항목을 확인하고 있어요."
        :skeleton-count="2"
      />

      <UiStateView
        v-else-if="errorMessage"
        state="error"
        compact
        title="상품정보제공고시를 불러오지 못했어요"
        :description="errorMessage"
        action-label="다시 시도"
        @action="emit('retry')"
      />

      <template v-else-if="notice">
        <section class="wm-notice-sheet__section" aria-label="상품 정보 고시 항목">
          <h4 class="wm-notice-sheet__section-title">상품 정보</h4>

          <dl
            v-if="notice.fields.length > 0 || notice.quality_assurance"
            class="wm-notice-sheet__list"
          >
            <div v-for="field in notice.fields" :key="field.field_key" class="wm-notice-sheet__row">
              <dt class="wm-notice-sheet__term">{{ field.label }}</dt>
              <dd class="wm-notice-sheet__value">{{ field.value || '상세 페이지 참조' }}</dd>
            </div>
            <div v-if="notice.quality_assurance" class="wm-notice-sheet__row">
              <dt class="wm-notice-sheet__term">품질보증 / A/S</dt>
              <dd class="wm-notice-sheet__value">{{ notice.quality_assurance }}</dd>
            </div>
          </dl>

          <p v-else class="wm-notice-sheet__empty">등록된 고시 항목이 없어요.</p>
        </section>

        <section class="wm-notice-sheet__note" aria-label="고시 안내">
          <h4 class="wm-notice-sheet__section-title">안내</h4>
          <p class="wm-notice-sheet__note-text">
            상품정보제공고시는 판매업체가 입력한 품목별 기본 정보이며, 공식 인증·리콜 조회 결과를
            대신하지 않아요.
          </p>
        </section>
      </template>
    </div>

    <template #footer>
      <UiButton tone="brand" variant="solid" full-width @click="close">
        상품 상세정보로 돌아가기
      </UiButton>
    </template>
  </UiBottomSheet>
</template>

<style scoped>
.wm-notice-sheet {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}

.wm-notice-sheet__header {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-notice-sheet__product {
  margin: 0;
  font-size: var(--wm-text-h2-size);
  line-height: var(--wm-text-h2-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-notice-sheet__group {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-notice-sheet__section {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-notice-sheet__section-title {
  margin: 0;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-notice-sheet__list {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-notice-sheet__row {
  display: grid;
  grid-template-columns: 112px minmax(0, 1fr);
  gap: var(--wm-space-3);
  align-items: start;
}

.wm-notice-sheet__term {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}

.wm-notice-sheet__value {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  white-space: pre-line;
  word-break: keep-all;
}

.wm-notice-sheet__empty {
  margin: 0;
  font-size: var(--wm-text-label-size);
  color: var(--wm-color-sub);
}

.wm-notice-sheet__note {
  padding-top: var(--wm-space-4);
  border-top: 1px solid var(--wm-color-line);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-notice-sheet__note-text {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}
</style>
