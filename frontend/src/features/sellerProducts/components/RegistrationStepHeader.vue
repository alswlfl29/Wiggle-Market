<script setup lang="ts">
import { computed } from 'vue';

export interface RegistrationStepHeaderProps {
  stepNumber: number;
  totalSteps: number;
  progressLabel: string;
}

const props = defineProps<RegistrationStepHeaderProps>();

const progressPercent = computed(() => {
  if (props.totalSteps <= 0) {
    return 0;
  }
  return Math.min(100, Math.max(0, Math.round((props.stepNumber / props.totalSteps) * 100)));
});
</script>

<template>
  <section class="wm-reg-progress" aria-label="상품 등록 진행 단계">
    <div class="wm-reg-progress__meta">
      <p class="wm-reg-progress__label">{{ progressLabel }}</p>
      <span class="wm-reg-progress__count" aria-hidden="true"
        >{{ stepNumber }} / {{ totalSteps }}</span
      >
    </div>
    <div
      class="wm-reg-progress__track"
      role="progressbar"
      :aria-valuenow="stepNumber"
      :aria-valuemin="1"
      :aria-valuemax="totalSteps"
      :aria-label="`${totalSteps}단계 중 ${stepNumber}단계`"
    >
      <div class="wm-reg-progress__fill" :style="{ width: `${progressPercent}%` }" />
    </div>
  </section>
</template>

<style scoped>
.wm-reg-progress {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
  margin-bottom: var(--wm-space-5);
}

.wm-reg-progress__meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-reg-progress__label {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
  font-weight: 500;
}

.wm-reg-progress__count {
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-muted);
  font-variant-numeric: tabular-nums;
}

.wm-reg-progress__track {
  width: 100%;
  height: 4px;
  border-radius: var(--wm-radius-full);
  background-color: var(--wm-color-line);
  overflow: hidden;
}

.wm-reg-progress__fill {
  height: 100%;
  border-radius: var(--wm-radius-full);
  background-color: var(--wm-color-brand-primary);
  transition: width var(--wm-transition-fast);
}
</style>
