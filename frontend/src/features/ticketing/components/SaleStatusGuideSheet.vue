<script setup lang="ts">
import { computed } from 'vue';
import { UiBadge, UiBottomSheet, UiButton } from '../../../components/ui';
import type { SaleDisplayStatus } from '../types';
import { getSaleStatusGuideItems } from '../utils/saleState';

const props = defineProps<{
  open: boolean;
  currentStatus: SaleDisplayStatus;
  hasPendingOrder: boolean;
  startsAt?: string;
}>();

const emit = defineEmits<{
  'update:open': [value: boolean];
}>();

const guideItems = computed(() => getSaleStatusGuideItems(props.startsAt));

const activeKey = computed(() => (props.hasPendingOrder ? 'CHECKING_ORDER' : props.currentStatus));

function close() {
  emit('update:open', false);
}
</script>

<template>
  <UiBottomSheet
    :open="open"
    title="판매 상태별 안내"
    height="hug"
    @update:open="emit('update:open', $event)"
  >
    <ul class="wm-status-guide" data-testid="sale-status-guide-list">
      <li
        v-for="item in guideItems"
        :key="item.key"
        class="wm-status-guide__item"
        :class="{ 'wm-status-guide__item--active': item.key === activeKey }"
      >
        <div class="wm-status-guide__head">
          <span class="wm-status-guide__title">{{ item.title }}</span>
          <UiBadge
            v-if="item.key === activeKey"
            label="현재 상태"
            tone="brand"
            variant="solid"
            size="small"
          />
        </div>
        <p class="wm-status-guide__desc">{{ item.description }}</p>
      </li>
    </ul>

    <template #footer>
      <UiButton tone="brand" variant="solid" full-width @click="close">확인</UiButton>
    </template>
  </UiBottomSheet>
</template>

<style scoped>
.wm-status-guide {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-status-guide__item {
  padding: var(--wm-space-3) var(--wm-space-4);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-white);
}

.wm-status-guide__item--active {
  border-color: var(--wm-color-brand-primary);
  background-color: var(--wm-color-brand-surface);
}

.wm-status-guide__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-status-guide__title {
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-status-guide__desc {
  margin: var(--wm-space-1) 0 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}
</style>
