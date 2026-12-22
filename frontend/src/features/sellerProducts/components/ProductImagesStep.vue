<script setup lang="ts">
import { computed, reactive, ref } from 'vue';
import { UiBadge, UiButton } from '../../../components/ui';
import type { UploadedGalleryImage } from '../types';
import { MAX_GALLERY_IMAGES } from '../utils/descriptionDoc';
import { formatByteSize } from '../utils/productImageUpload';

export interface ProductImagesStepProps {
  images: UploadedGalleryImage[];
  uploading: boolean;
  error: string | null;
}

const props = defineProps<ProductImagesStepProps>();

const emit = defineEmits<{
  uploadFiles: [files: File[]];
  setRepresentative: [index: number];
  moveImage: [fromIndex: number, toIndex: number];
  removeImage: [index: number];
}>();

const fileInputRef = ref<HTMLInputElement | null>(null);
const failedImageIds = reactive<Record<string, boolean>>({});

const isFull = computed(() => props.images.length >= MAX_GALLERY_IMAGES);
const addButtonLabel = computed(() =>
  props.uploading
    ? '이미지 업로드 중...'
    : `+ 이미지 추가 · ${props.images.length} / ${MAX_GALLERY_IMAGES}`,
);

function openFilePicker() {
  if (props.uploading || isFull.value) {
    return;
  }
  fileInputRef.value?.click();
}

function handleFileChange(event: Event) {
  const input = event.target as HTMLInputElement;
  const selected = input.files ? Array.from(input.files) : [];
  input.value = '';
  if (selected.length > 0) {
    emit('uploadFiles', selected);
  }
}

function handleThumbError(id: string) {
  failedImageIds[id] = true;
}
</script>

<template>
  <section class="wm-images-step" data-testid="product-images-step">
    <header class="wm-images-step__header">
      <h2 class="wm-images-step__title">사진으로 상품을 보여주세요</h2>
      <p class="wm-images-step__subtitle">
        대표 이미지 1개와 추가 이미지 최대 {{ MAX_GALLERY_IMAGES - 1 }}개
      </p>
      <p class="wm-images-step__policy">
        JPEG·PNG 파일, 1장당 최대 5MiB · 본문 이미지와 별도로 최대 {{ MAX_GALLERY_IMAGES }}장까지
        등록할 수 있어요. 본인이 업로드한 상품 갤러리 파일만 연결됩니다.
      </p>
    </header>

    <div v-if="error" class="wm-images-step__error" role="alert" data-testid="gallery-upload-error">
      {{ error }}
    </div>

    <div class="wm-images-step__upload-bar">
      <input
        ref="fileInputRef"
        type="file"
        accept="image/jpeg,image/png"
        multiple
        class="wm-images-step__file-input"
        aria-label="상품 갤러리 이미지 파일 선택"
        data-testid="gallery-file-input"
        @change="handleFileChange"
      />
      <UiButton
        type="button"
        variant="outlined"
        tone="brand"
        size="large"
        full-width
        :loading="uploading"
        :disabled="isFull"
        data-testid="gallery-add-button"
        @click="openFilePicker"
      >
        {{ addButtonLabel }}
      </UiButton>
      <p v-if="isFull" class="wm-images-step__full-note" data-testid="gallery-full-notice">
        최대 {{ MAX_GALLERY_IMAGES }}장이 모두 등록되었어요. 이미지를 삭제하면 새 이미지를 추가할 수
        있어요.
      </p>
    </div>

    <div v-if="images.length === 0" class="wm-images-step__empty" data-testid="gallery-empty-state">
      <p class="wm-images-step__empty-title">아직 등록된 상품 이미지가 없어요</p>
      <p class="wm-images-step__empty-desc">
        최소 1장의 대표 이미지를 올려야 다음 단계로 이동할 수 있어요.
      </p>
    </div>

    <ol
      v-else
      class="wm-images-step__list"
      aria-label="등록된 상품 이미지 목록"
      data-testid="gallery-image-list"
    >
      <li
        v-for="(image, index) in images"
        :key="image.id"
        class="wm-gallery-item"
        :class="{ 'wm-gallery-item--rep': index === 0 }"
        :data-testid="`gallery-item-${index}`"
        :data-file-id="image.id"
      >
        <div class="wm-gallery-item__thumb-wrap">
          <div
            v-if="failedImageIds[image.id]"
            class="wm-gallery-item__thumb-fallback"
            role="img"
            :aria-label="`${index === 0 ? '대표' : `추가 ${index}`} 이미지 미리보기 실패`"
          >
            미리보기 실패
          </div>
          <img
            v-else
            :src="image.content_url"
            :alt="`${index === 0 ? '대표' : `추가 ${index}`} 상품 이미지`"
            class="wm-gallery-item__thumb"
            @error="handleThumbError(image.id)"
          />
          <UiBadge
            :tone="index === 0 ? 'brand' : 'neutral'"
            size="small"
            class="wm-gallery-item__badge"
            :data-testid="`gallery-item-badge-${index}`"
          >
            {{ index === 0 ? '대표' : `추가 ${index}` }}
          </UiBadge>
        </div>

        <div class="wm-gallery-item__info">
          <p class="wm-gallery-item__name">
            {{ image.file_name || `이미지 #${image.id}` }}
          </p>
          <p class="wm-gallery-item__meta">
            {{ image.mime_type === 'image/png' ? 'PNG' : 'JPEG' }} ·
            {{ formatByteSize(image.byte_size) }} · 순서 {{ index + 1 }}
          </p>

          <div class="wm-gallery-item__controls">
            <button
              v-if="index > 0"
              type="button"
              class="wm-gallery-item__btn wm-gallery-item__btn--primary"
              :data-testid="`gallery-set-rep-${index}`"
              @click="emit('setRepresentative', index)"
            >
              대표로 지정
            </button>
            <button
              type="button"
              class="wm-gallery-item__btn"
              :disabled="index === 0"
              :aria-label="`${index + 1}번 이미지를 앞으로 이동`"
              :data-testid="`gallery-move-prev-${index}`"
              @click="emit('moveImage', index, index - 1)"
            >
              앞으로
            </button>
            <button
              type="button"
              class="wm-gallery-item__btn"
              :disabled="index === images.length - 1"
              :aria-label="`${index + 1}번 이미지를 뒤로 이동`"
              :data-testid="`gallery-move-next-${index}`"
              @click="emit('moveImage', index, index + 1)"
            >
              뒤로
            </button>
            <button
              type="button"
              class="wm-gallery-item__btn wm-gallery-item__btn--danger"
              :aria-label="`${index === 0 ? '대표' : `추가 ${index}`} 이미지 삭제`"
              :data-testid="`gallery-remove-${index}`"
              @click="emit('removeImage', index)"
            >
              삭제
            </button>
          </div>
        </div>
      </li>
    </ol>

    <aside class="wm-images-step__guide">
      <p class="wm-images-step__guide-title">첫 사진이 대표 이미지가 돼요</p>
      <p class="wm-images-step__guide-desc">
        이미지를 선택해 순서를 바꾸거나 삭제할 수 있어요. 상품이 잘 보이는 선명한 사진을 올려주세요.
      </p>
    </aside>
  </section>
</template>

<style scoped>
.wm-images-step {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-images-step__header {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-images-step__title {
  margin: 0;
  font-size: var(--wm-text-h2-size);
  line-height: var(--wm-text-h2-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-images-step__subtitle {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-ink);
}

.wm-images-step__policy {
  margin: var(--wm-space-1) 0 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-images-step__error {
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-error);
  background-color: var(--wm-color-error-surface);
  color: var(--wm-color-error);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
}

.wm-images-step__upload-bar {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-images-step__file-input {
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

.wm-images-step__full-note {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-images-step__empty {
  padding: var(--wm-space-6) var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  border: 1px dashed var(--wm-color-line);
  background-color: var(--wm-color-soft);
  text-align: center;
}

.wm-images-step__empty-title {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 600;
  color: var(--wm-color-ink);
}

.wm-images-step__empty-desc {
  margin: var(--wm-space-1) 0 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-images-step__list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-gallery-item {
  display: flex;
  gap: var(--wm-space-3);
  padding: var(--wm-space-3);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-white);
}

.wm-gallery-item--rep {
  border-color: var(--wm-color-brand-primary);
  background-color: var(--wm-color-soft);
}

.wm-gallery-item__thumb-wrap {
  position: relative;
  flex: 0 0 84px;
  width: 84px;
  height: 84px;
  border-radius: var(--wm-radius-sm);
  overflow: hidden;
  background-color: var(--wm-color-gray);
}

.wm-gallery-item__thumb {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.wm-gallery-item__thumb-fallback {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: var(--wm-space-1);
  text-align: center;
  font-size: var(--wm-text-caption-size);
  color: var(--wm-color-sub);
}

.wm-gallery-item__badge {
  position: absolute;
  top: 4px;
  left: 4px;
}

.wm-gallery-item__info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-gallery-item__name {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-ink);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.wm-gallery-item__meta {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-gallery-item__controls {
  display: flex;
  flex-wrap: wrap;
  gap: var(--wm-space-1);
}

.wm-gallery-item__btn {
  min-height: 32px;
  padding: 0 var(--wm-space-2);
  border-radius: var(--wm-radius-sm);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-white);
  color: var(--wm-color-ink);
  font-size: var(--wm-text-caption-size);
  font-weight: 600;
  cursor: pointer;
}

.wm-gallery-item__btn--primary {
  border-color: var(--wm-color-brand-primary);
  background-color: var(--wm-color-brand-surface);
  color: var(--wm-color-ink);
}

.wm-gallery-item__btn--danger {
  color: var(--wm-color-error);
  border-color: var(--wm-color-error);
}

.wm-gallery-item__btn:disabled {
  background-color: var(--wm-color-gray);
  border-color: var(--wm-color-line);
  color: var(--wm-color-muted);
  cursor: not-allowed;
}

.wm-gallery-item__btn:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-images-step__guide {
  padding: var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-soft);
  border: 1px solid var(--wm-color-line);
}

.wm-images-step__guide-title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-images-step__guide-desc {
  margin: var(--wm-space-1) 0 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}
</style>
