<script setup lang="ts">
import { UiBottomSheet, UiButton } from '../../../components/ui';

defineProps<{
  open: boolean;
  isGuest: boolean;
}>();

const emit = defineEmits<{
  'update:open': [value: boolean];
  report: [];
}>();

function handleReportClick() {
  emit('update:open', false);
  emit('report');
}
</script>

<template>
  <UiBottomSheet
    :open="open"
    title="게시글 신고"
    description="부적절한 내용이나 거래 문제가 있다면 신고할 수 있어요."
    height="hug"
    data-testid="trade-report-sheet"
    @update:open="emit('update:open', $event)"
  >
    <div class="wm-trade-report-sheet">
      <p v-if="isGuest" class="wm-trade-report-sheet__notice" data-testid="trade-report-guest-note">
        신고 접수는 일반 회원 로그인 후 진행할 수 있어요.
      </p>
      <UiButton
        variant="outlined"
        tone="danger"
        size="large"
        full-width
        data-testid="trade-report-confirm-button"
        @click="handleReportClick"
      >
        {{ isGuest ? '로그인하고 이 게시글 신고하기' : '이 게시글 신고하기' }}
      </UiButton>
    </div>
  </UiBottomSheet>
</template>

<style scoped>
.wm-trade-report-sheet {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
  padding-bottom: var(--wm-space-2);
}

.wm-trade-report-sheet__notice {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}
</style>
