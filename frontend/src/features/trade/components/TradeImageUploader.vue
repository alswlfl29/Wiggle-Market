<script setup lang="ts">
import { computed, reactive, ref } from 'vue';
import { UiBadge, UiButton } from '../../../components/ui';
import type { TradeFormImageItem } from '../types';
import { formatByteSize, MAX_TRADE_IMAGES } from '../utils/tradeWriteForm';

export interface TradeImageUploaderProps {
  images: TradeFormImageItem[];
  uploading: boolean;
  disabled?: boolean;
  error?: string | null;
}

const props = withDefaults(defineProps<TradeImageUploaderProps>(), {
  disabled: false,
  error: null,
});

const emit = defineEmits<{
  selectFiles: [files: File[]];
  setRepresentative: [index: number];
  moveImage: [fromIndex: number, toIndex: number];
  removeImage: [index: number];
}>();

const fileInputRef = ref<HTMLInputElement | null>(null);
const failedImageIds = reactive<Record<string, boolean>>({});

const isFull = computed(() => props.images.length >= MAX_TRADE_IMAGES);
const isScrollable = computed(() => props.images.length >= 3);
const addButtonLabel = computed(() =>
  props.uploading
    ? '사진 업로드 중...'
    : `+ 사진 추가 · ${props.images.length} / ${MAX_TRADE_IMAGES}`,
);

function openFilePicker() {
  if (props.uploading || props.disabled) {
    return;
  }
  fileInputRef.value?.click();
}

function handleFileChange(event: Event) {
  const input = event.target as HTMLInputElement;
  const selected = input.files ? Array.from(input.files) : [];
  input.value = '';
  if (selected.length > 0) {
    emit('selectFiles', selected);
  }
}

function handleThumbError(id: string) {
  failedImageIds[id] = true;
}
</script>

<template>
  <section class="wm-trade-uploader" aria-label="물품 사진 첨부" data-testid="trade-image-uploader">
    <input
      ref="fileInputRef"
      type="file"
      accept="image/jpeg,image/png"
      multiple
      class="wm-trade-uploader__file-input"
      aria-label="나눔·중고 사진 파일 선택"
      data-testid="trade-image-file-input"
      @change="handleFileChange"
    />

    <UiButton
      type="button"
      variant="outlined"
      tone="neutral"
      size="large"
      full-width
      :loading="uploading"
      loading-label="사진 업로드 중"
      :disabled="disabled"
      class="wm-trade-uploader__add-btn"
      data-testid="trade-image-add-button"
      @click="openFilePicker"
    >
      {{ addButtonLabel }}
    </UiButton>

    <p class="wm-trade-uploader__hint">
      사진은 선택 사항이에요 (0~{{ MAX_TRADE_IMAGES }}장 · JPEG/PNG · 1장당 최대 5MiB). 첫 번째
      사진이 대표 사진으로 표시돼요.
    </p>

    <p v-if="isFull" class="wm-trade-uploader__full-note" data-testid="trade-image-full-notice">
      최대 {{ MAX_TRADE_IMAGES }}장이 모두 등록되었어요. 기존 사진을 삭제하면 새 사진을 추가할 수
      있어요.
    </p>

    <div
      v-if="error"
      class="wm-trade-uploader__error"
      role="alert"
      data-testid="trade-image-upload-error"
    >
      {{ error }}
    </div>

    <div
      v-if="images.length > 0"
      class="wm-trade-uploader__list-box"
      :class="{ 'wm-trade-uploader__list-box--scrollable': isScrollable }"
      :data-scrollable="isScrollable ? 'true' : 'false'"
      data-testid="trade-image-scroll-area"
    >
      <p
        v-if="isScrollable"
        class="wm-trade-uploader__scroll-hint"
        data-testid="trade-image-scroll-hint"
      >
        등록된 사진 {{ images.length }}장 · 아래로 스크롤해 확인하고 순서를 바꿀 수 있어요.
      </p>

      <ol
        class="wm-trade-uploader__list"
        aria-label="첨부된 물품 사진 목록"
        data-testid="trade-image-list"
      >
        <li
          v-for="(image, index) in images"
          :key="image.id"
          class="wm-trade-uploader__item"
          :class="{ 'wm-trade-uploader__item--rep': index === 0 }"
          :data-testid="`trade-image-item-${index}`"
          :data-file-id="image.id"
        >
          <div class="wm-trade-uploader__thumb-wrap">
            <div
              v-if="failedImageIds[image.id]"
              class="wm-trade-uploader__thumb-fallback"
              role="img"
              :aria-label="`${index === 0 ? '대표' : `사진 ${index + 1}`} 미리보기 실패`"
            >
              미리보기 실패
            </div>
            <img
              v-else
              :src="image.content_url"
              :alt="`${index === 0 ? '대표' : `사진 ${index + 1}`} 물품 이미지`"
              class="wm-trade-uploader__thumb"
              @error="handleThumbError(image.id)"
            />
            <UiBadge
              :label="index === 0 ? '대표' : `${index + 1}`"
              :tone="index === 0 ? 'brand' : 'neutral'"
              variant="solid"
              size="small"
              class="wm-trade-uploader__badge"
              :data-testid="`trade-image-badge-${index}`"
            />
          </div>

          <div class="wm-trade-uploader__info">
            <p class="wm-trade-uploader__name">
              {{ image.file_name || `사진 #${image.id}` }}
            </p>
            <p class="wm-trade-uploader__meta">
              {{ image.mime_type === 'image/png' ? 'PNG' : 'JPEG' }} ·
              {{ formatByteSize(image.byte_size) }} · 순서 {{ index + 1 }}
            </p>

            <div class="wm-trade-uploader__controls">
              <button
                v-if="index > 0"
                type="button"
                class="wm-trade-uploader__ctrl-btn wm-trade-uploader__ctrl-btn--primary"
                :disabled="disabled || uploading"
                :data-testid="`trade-image-set-rep-${index}`"
                @click="emit('setRepresentative', index)"
              >
                대표로 지정
              </button>
              <button
                type="button"
                class="wm-trade-uploader__ctrl-btn"
                :disabled="disabled || uploading || index === 0"
                :aria-label="`${index + 1}번 사진을 앞으로 이동`"
                :data-testid="`trade-image-move-prev-${index}`"
                @click="emit('moveImage', index, index - 1)"
              >
                앞으로
              </button>
              <button
                type="button"
                class="wm-trade-uploader__ctrl-btn"
                :disabled="disabled || uploading || index === images.length - 1"
                :aria-label="`${index + 1}번 사진을 뒤로 이동`"
                :data-testid="`trade-image-move-next-${index}`"
                @click="emit('moveImage', index, index + 1)"
              >
                뒤로
              </button>
              <button
                type="button"
                class="wm-trade-uploader__ctrl-btn wm-trade-uploader__ctrl-btn--danger"
                :disabled="disabled || uploading"
                :aria-label="`${index === 0 ? '대표' : `${index + 1}번`} 사진 삭제`"
                :data-testid="`trade-image-remove-${index}`"
                @click="emit('removeImage', index)"
              >
                삭제
              </button>
            </div>
          </div>
        </li>
      </ol>
    </div>
  </section>
</template>

<style scoped>
.wm-trade-uploader {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-trade-uploader__file-input {
  position: absolute;
  width: 1px;
  height: 1px;
  padding: 0;
  margin: -1px;
  overflow: hidden;
  clip: rect(0, 0, 0, 0);
  white-space: nowrap;
  border: 0;
}

.wm-trade-uploader__add-btn {
  background-color: var(--wm-color-gray);
}

.wm-trade-uploader__hint {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-trade-uploader__full-note {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-ink);
  font-weight: 600;
}

.wm-trade-uploader__error {
  padding: var(--wm-space-3);
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-error-surface);
  border: 1px solid var(--wm-color-error);
  color: var(--wm-color-error);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
}

.wm-trade-uploader__list-box {
  margin-top: var(--wm-space-2);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-trade-uploader__list-box--scrollable {
  padding: var(--wm-space-3);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-soft);
}

.wm-trade-uploader__scroll-hint {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
  font-weight: 600;
}

.wm-trade-uploader__list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-trade-uploader__list-box--scrollable .wm-trade-uploader__list {
  max-height: 296px;
  overflow-y: auto;
  padding-right: 4px;
  overscroll-behavior: contain;
  -webkit-overflow-scrolling: touch;
}

.wm-trade-uploader__item {
  display: grid;
  grid-template-columns: 76px minmax(0, 1fr);
  gap: var(--wm-space-3);
  padding: var(--wm-space-3);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-white);
}

.wm-trade-uploader__item--rep {
  border-color: var(--wm-color-brand-primary);
  background-color: var(--wm-color-soft);
}

.wm-trade-uploader__thumb-wrap {
  position: relative;
  width: 76px;
  height: 76px;
  border-radius: var(--wm-radius-sm);
  overflow: hidden;
  background-color: var(--wm-color-gray);
}

.wm-trade-uploader__thumb {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.wm-trade-uploader__thumb-fallback {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 4px;
  text-align: center;
  font-size: 11px;
  color: var(--wm-color-muted);
}

.wm-trade-uploader__badge {
  position: absolute;
  top: 4px;
  left: 4px;
}

.wm-trade-uploader__info {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
  min-width: 0;
}

.wm-trade-uploader__name {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-ink);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.wm-trade-uploader__meta {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-trade-uploader__controls {
  display: flex;
  flex-wrap: wrap;
  gap: var(--wm-space-1);
  margin-top: var(--wm-space-1);
}

.wm-trade-uploader__ctrl-btn {
  min-height: 32px;
  padding: 0 var(--wm-space-2);
  border-radius: var(--wm-radius-sm);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-white);
  font-family: var(--wm-font-sans);
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  font-weight: 600;
  color: var(--wm-color-ink);
  cursor: pointer;
}

.wm-trade-uploader__ctrl-btn:disabled {
  background-color: var(--wm-color-gray);
  color: var(--wm-color-muted);
  cursor: not-allowed;
}

.wm-trade-uploader__ctrl-btn--primary {
  border-color: var(--wm-color-brand-secondary);
  background-color: var(--wm-color-brand-surface);
}

.wm-trade-uploader__ctrl-btn--danger {
  border-color: var(--wm-color-error);
  color: var(--wm-color-error);
}

.wm-trade-uploader__ctrl-btn:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}
</style>
