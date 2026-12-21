<script setup lang="ts">
import UiButton, { type UiButtonTone } from './UiButton.vue';
import UiModal, { type UiModalCloseReason, type UiModalSize } from './UiModal.vue';

export type UiDialogVariant = 'confirm' | 'alert';
export type UiDialogCloseReason = UiModalCloseReason | 'cancel';

export interface UiDialogProps {
  open: boolean;
  title: string;
  description?: string;
  variant?: UiDialogVariant;
  size?: UiModalSize;
  confirmLabel?: string;
  cancelLabel?: string;
  confirmTone?: UiButtonTone;
  loading?: boolean;
  loadingLabel?: string;
  confirmDisabled?: boolean;
  closeOnBackdrop?: boolean;
  closeOnEsc?: boolean;
  showCloseButton?: boolean;
  teleport?: boolean | string;
}

const props = withDefaults(defineProps<UiDialogProps>(), {
  description: undefined,
  variant: 'confirm',
  size: 'medium',
  confirmLabel: '확인',
  cancelLabel: '취소',
  confirmTone: 'brand',
  loading: false,
  loadingLabel: '확인 중',
  confirmDisabled: false,
  closeOnBackdrop: true,
  closeOnEsc: true,
  showCloseButton: true,
  teleport: true,
});

const emit = defineEmits<{
  'update:open': [value: boolean];
  confirm: [];
  cancel: [];
  close: [reason: UiDialogCloseReason];
}>();

function handleModalOpenChange(nextOpen: boolean) {
  emit('update:open', nextOpen);
}

function handleModalClose(reason: UiModalCloseReason) {
  emit('close', reason);
}

function handleCancel() {
  if (props.loading) {
    return;
  }
  emit('cancel');
  emit('close', 'cancel');
  emit('update:open', false);
}

function handleConfirm() {
  if (props.loading || props.confirmDisabled) {
    return;
  }
  emit('confirm');
}
</script>

<template>
  <UiModal
    :open="open"
    :title="title"
    :description="description"
    :size="size"
    :close-on-backdrop="closeOnBackdrop"
    :close-on-esc="closeOnEsc"
    :show-close-button="showCloseButton"
    :loading="loading"
    :teleport="teleport"
    @update:open="handleModalOpenChange"
    @close="handleModalClose"
  >
    <slot />

    <template #footer>
      <slot name="footer">
        <div
          class="wm-dialog__actions"
          :class="{ 'wm-dialog__actions--single': variant === 'alert' }"
        >
          <UiButton
            v-if="variant === 'confirm'"
            variant="outlined"
            tone="neutral"
            full-width
            :disabled="loading"
            @click="handleCancel"
          >
            {{ cancelLabel }}
          </UiButton>
          <UiButton
            variant="solid"
            :tone="confirmTone"
            full-width
            :disabled="confirmDisabled"
            :loading="loading"
            :loading-label="loadingLabel"
            @click="handleConfirm"
          >
            {{ confirmLabel }}
          </UiButton>
        </div>
      </slot>
    </template>
  </UiModal>
</template>

<style scoped>
.wm-dialog__actions {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--wm-space-2);
}

.wm-dialog__actions--single {
  grid-template-columns: minmax(0, 1fr);
}
</style>
