<script setup lang="ts">
import { computed } from 'vue';
import UiButton, { type UiButtonTone } from './UiButton.vue';

export type UiStateViewType = 'loading' | 'empty' | 'error' | 'forbidden';

export interface UiStateViewProps {
  state: UiStateViewType;
  title?: string;
  description?: string;
  actionLabel?: string;
  secondaryActionLabel?: string;
  actionTone?: UiButtonTone;
  actionLoading?: boolean;
  actionLoadingLabel?: string;
  skeletonCount?: number;
  compact?: boolean;
}

const DEFAULT_COPY: Record<
  UiStateViewType,
  { title: string; description: string; actionLabel?: string }
> = {
  loading: {
    title: '불러오는 중',
    description: '상품 정보를 불러오고 있어요.',
  },
  empty: {
    title: '아직 등록된 물품이 없어요',
    description: '다른 지역이나 카테고리를 선택해 보세요.',
    actionLabel: '홈으로 이동',
  },
  error: {
    title: '연결을 확인해 주세요',
    description: '정보를 불러오지 못했어요. 잠시 후 다시 시도해 주세요.',
    actionLabel: '다시 시도',
  },
  forbidden: {
    title: '이 화면을 볼 수 없어요',
    description: '접근 권한을 확인하거나 홈으로 이동해 주세요.',
    actionLabel: '홈으로 이동',
  },
};

const props = withDefaults(defineProps<UiStateViewProps>(), {
  title: undefined,
  description: undefined,
  actionLabel: undefined,
  secondaryActionLabel: undefined,
  actionTone: 'brand',
  actionLoading: false,
  actionLoadingLabel: '확인 중',
  skeletonCount: 3,
  compact: false,
});

const emit = defineEmits<{
  action: [];
  secondaryAction: [];
}>();

const resolvedTitle = computed(() => props.title ?? DEFAULT_COPY[props.state].title);
const resolvedDescription = computed(
  () => props.description ?? DEFAULT_COPY[props.state].description,
);
const resolvedActionLabel = computed(() => {
  if (props.actionLabel !== undefined) {
    return props.actionLabel;
  }
  return DEFAULT_COPY[props.state].actionLabel;
});

const isBoxedDescription = computed(() => props.state === 'error' || props.state === 'forbidden');

const ariaRole = computed(() => (props.state === 'error' ? 'alert' : 'status'));
const ariaLive = computed(() => (props.state === 'error' ? 'assertive' : 'polite'));

const skeletonItems = computed(() =>
  Array.from({ length: Math.max(1, props.skeletonCount) }, (_, idx) => idx),
);

function handlePrimaryAction() {
  if (props.actionLoading) {
    return;
  }
  emit('action');
}

function handleSecondaryAction() {
  if (props.actionLoading) {
    return;
  }
  emit('secondaryAction');
}
</script>

<template>
  <section
    class="wm-state-view"
    :class="[`wm-state-view--${state}`, { 'wm-state-view--compact': compact }]"
    :role="ariaRole"
    :aria-live="ariaLive"
    :aria-busy="state === 'loading' ? 'true' : undefined"
    :data-state-type="state"
  >
    <div v-if="$slots.icon" class="wm-state-view__icon" aria-hidden="true">
      <slot name="icon" />
    </div>

    <h2 class="wm-state-view__title">{{ resolvedTitle }}</h2>

    <div
      v-if="isBoxedDescription"
      class="wm-state-view__box"
      :class="`wm-state-view__box--${state}`"
    >
      <span class="wm-state-view__box-icon" aria-hidden="true">
        <svg v-if="state === 'error'" width="20" height="20" viewBox="0 0 24 24" fill="none">
          <circle cx="12" cy="12" r="9.5" stroke="currentColor" stroke-width="1.8" />
          <path
            d="M12 7.5v5.5M12 16.5h.01"
            stroke="currentColor"
            stroke-width="2"
            stroke-linecap="round"
          />
        </svg>
        <svg v-else width="20" height="20" viewBox="0 0 24 24" fill="none">
          <rect
            x="5"
            y="11"
            width="14"
            height="9"
            rx="2"
            stroke="currentColor"
            stroke-width="1.8"
          />
          <path
            d="M8 11V8a4 4 0 118 0v3"
            stroke="currentColor"
            stroke-width="1.8"
            stroke-linecap="round"
          />
        </svg>
      </span>
      <p class="wm-state-view__box-text">{{ resolvedDescription }}</p>
    </div>

    <p v-else class="wm-state-view__description">{{ resolvedDescription }}</p>

    <div v-if="$slots.default" class="wm-state-view__extra">
      <slot />
    </div>

    <div
      v-if="state === 'loading'"
      class="wm-state-view__skeletons"
      aria-hidden="true"
      data-testid="wm-state-skeletons"
    >
      <div v-for="item in skeletonItems" :key="item" class="wm-state-view__skeleton-card">
        <span class="wm-state-view__skeleton-thumb" />
        <div class="wm-state-view__skeleton-lines">
          <span class="wm-state-view__skeleton-line wm-state-view__skeleton-line--long" />
          <span class="wm-state-view__skeleton-line wm-state-view__skeleton-line--medium" />
          <span class="wm-state-view__skeleton-line wm-state-view__skeleton-line--short" />
        </div>
      </div>
    </div>

    <div
      v-if="$slots.actions || resolvedActionLabel || secondaryActionLabel"
      class="wm-state-view__actions"
    >
      <slot name="actions">
        <UiButton
          v-if="resolvedActionLabel"
          variant="solid"
          :tone="actionTone"
          full-width
          :loading="actionLoading"
          :loading-label="actionLoadingLabel"
          @click="handlePrimaryAction"
        >
          {{ resolvedActionLabel }}
        </UiButton>
        <UiButton
          v-if="secondaryActionLabel"
          variant="outlined"
          tone="neutral"
          full-width
          :disabled="actionLoading"
          @click="handleSecondaryAction"
        >
          {{ secondaryActionLabel }}
        </UiButton>
      </slot>
    </div>
  </section>
</template>

<style scoped>
.wm-state-view {
  display: flex;
  flex-direction: column;
  width: 100%;
  box-sizing: border-box;
  padding: var(--wm-space-6) var(--wm-gutter);
}

.wm-state-view--compact {
  padding: var(--wm-space-4);
}

.wm-state-view__icon {
  margin-bottom: var(--wm-space-3);
  color: var(--wm-color-sub);
}

.wm-state-view__title {
  margin: 0;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-state-view--compact .wm-state-view__title {
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
}

.wm-state-view__description {
  margin: var(--wm-space-2) 0 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  color: var(--wm-color-sub);
  white-space: pre-line;
  word-break: keep-all;
}

.wm-state-view__box {
  display: flex;
  align-items: flex-start;
  gap: var(--wm-space-3);
  margin-top: var(--wm-space-4);
  padding: var(--wm-card-padding);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-white);
}

.wm-state-view__box--error {
  border-color: var(--wm-color-error);
}

.wm-state-view__box--error .wm-state-view__box-icon {
  color: var(--wm-color-error);
}

.wm-state-view__box--forbidden {
  border-color: var(--wm-color-line);
}

.wm-state-view__box--forbidden .wm-state-view__box-icon {
  color: var(--wm-color-sub);
}

.wm-state-view__box-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  margin-top: 2px;
}

.wm-state-view__box-text {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  white-space: pre-line;
  word-break: keep-all;
}

.wm-state-view__extra {
  margin-top: var(--wm-space-3);
}

.wm-state-view__skeletons {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-6);
  margin-top: var(--wm-space-4);
}

.wm-state-view__skeleton-card {
  display: flex;
  align-items: flex-start;
  gap: var(--wm-space-4);
}

.wm-state-view__skeleton-thumb {
  width: 76px;
  height: 76px;
  flex-shrink: 0;
  border-radius: var(--wm-radius-sm);
  background-color: var(--wm-color-gray);
  animation: wm-skeleton-pulse 1.4s ease-in-out infinite;
}

.wm-state-view__skeleton-lines {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
  flex: 1;
  padding-top: var(--wm-space-1);
}

.wm-state-view__skeleton-line {
  display: block;
  height: 14px;
  border-radius: var(--wm-radius-sm);
  background-color: var(--wm-color-gray);
  animation: wm-skeleton-pulse 1.4s ease-in-out infinite;
}

.wm-state-view__skeleton-line--long {
  width: 92%;
}

.wm-state-view__skeleton-line--medium {
  width: 68%;
}

.wm-state-view__skeleton-line--short {
  width: 44%;
}

.wm-state-view__actions {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  margin-top: var(--wm-space-5);
}

@keyframes wm-skeleton-pulse {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0.55;
  }
}

@media (prefers-reduced-motion: reduce) {
  .wm-state-view__skeleton-thumb,
  .wm-state-view__skeleton-line {
    animation: none;
  }
}
</style>
