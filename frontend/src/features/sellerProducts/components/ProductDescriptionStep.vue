<script setup lang="ts">
import Image from '@tiptap/extension-image';
import StarterKit from '@tiptap/starter-kit';
import { EditorContent, useEditor } from '@tiptap/vue-3';
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { UiButton } from '../../../components/ui';
import type { DescriptionDocNode } from '../../ticketing/types';
import type { UploadedSellerFile } from '../types';
import {
  extractFileIdFromContentUrl,
  inspectDescriptionDoc,
  isInternalFileContentUrl,
  MAX_DESCRIPTION_BYTES,
  MAX_DESCRIPTION_IMAGE_NODES,
  MAX_GALLERY_IMAGES,
} from '../utils/descriptionDoc';
import { formatByteSize } from '../utils/productImageUpload';

export interface ProductDescriptionStepProps {
  doc: DescriptionDocNode;
  galleryCount: number;
  uploadingBodyImage: boolean;
  error: string | null;
  uploadBodyImage: (file: File) => Promise<UploadedSellerFile | null>;
}

const props = defineProps<ProductDescriptionStepProps>();

const emit = defineEmits<{
  updateDoc: [doc: DescriptionDocNode];
  openPreview: [];
}>();

const SafeInternalImage = Image.extend({
  addAttributes() {
    return {
      src: {
        default: null,
        parseHTML: (element: HTMLElement) => {
          const src = element.getAttribute('src')?.trim() ?? '';
          return isInternalFileContentUrl(src) ? src : null;
        },
      },
      file_id: {
        default: null,
        parseHTML: (element: HTMLElement) => {
          const explicitId = element.getAttribute('data-file-id')?.trim();
          if (explicitId && /^[1-9][0-9]*$/.test(explicitId)) {
            return explicitId;
          }
          return extractFileIdFromContentUrl(element.getAttribute('src'));
        },
        renderHTML: (attributes: Record<string, unknown>) =>
          attributes.file_id ? { 'data-file-id': String(attributes.file_id) } : {},
      },
      alt: {
        default: '상품 상세 이미지',
      },
    };
  },
  parseHTML() {
    return [
      {
        tag: 'img[src]',
        getAttrs: (element: HTMLElement) => {
          const src = element.getAttribute('src')?.trim() ?? '';
          const fileId = extractFileIdFromContentUrl(src);
          if (!fileId) {
            return false;
          }
          return {
            src: `/api/v1/files/${fileId}/content`,
            file_id: fileId,
            alt: element.getAttribute('alt')?.trim() || '상품 상세 이미지',
          };
        },
      },
    ];
  },
});

const fileInputRef = ref<HTMLInputElement | null>(null);
const localNotice = ref<string | null>(null);
let isSyncingFromProp = false;

const editor = useEditor({
  content: props.doc,
  extensions: [
    StarterKit.configure({
      blockquote: false,
      code: false,
      codeBlock: false,
      horizontalRule: false,
      italic: false,
      link: false,
      strike: false,
      underline: false,
      heading: { levels: [2, 3] },
    }),
    SafeInternalImage.configure({
      allowBase64: false,
      inline: false,
    }),
  ],
  editorProps: {
    attributes: {
      class: 'wm-desc-editor__prose',
      'aria-label': '상품 상세설명 입력 영역',
      'data-testid': 'description-editor-content',
    },
    handlePaste(_view, event) {
      const html = event.clipboardData?.getData('text/html') ?? '';
      if (html) {
        if (/<script[\s>]/i.test(html) || /javascript:/i.test(html)) {
          localNotice.value = '스크립트나 위험한 HTML은 자동으로 제거됩니다.';
        } else if (/<img\b[^>]*src\s*=\s*["']?https?:/i.test(html)) {
          localNotice.value =
            '외부 이미지 URL은 붙여넣을 수 없어요. 본문 이미지 첨부 버튼을 사용해 주세요.';
        }
      }
      return false;
    },
  },
  onUpdate({ editor: currentEditor }) {
    if (isSyncingFromProp) {
      return;
    }
    emit('updateDoc', currentEditor.getJSON() as DescriptionDocNode);
  },
});

watch(
  () => props.doc,
  (nextDoc) => {
    const instance = editor.value;
    if (!instance) {
      return;
    }
    const currentJson = JSON.stringify(instance.getJSON());
    const nextJson = JSON.stringify(nextDoc);
    if (currentJson !== nextJson) {
      isSyncingFromProp = true;
      instance.commands.setContent(nextDoc, { emitUpdate: false });
      isSyncingFromProp = false;
    }
  },
  { deep: false },
);

onBeforeUnmount(() => {
  editor.value?.destroy();
});

const stats = computed(() => inspectDescriptionDoc(props.doc));
const isByteLimitExceeded = computed(() => stats.value.byteSize > MAX_DESCRIPTION_BYTES);
const isImageLimitExceeded = computed(
  () => stats.value.imageNodeCount > MAX_DESCRIPTION_IMAGE_NODES,
);
const isImageLimitReached = computed(
  () => stats.value.imageNodeCount >= MAX_DESCRIPTION_IMAGE_NODES,
);

function setParagraph() {
  editor.value?.chain().focus().setParagraph().run();
}

function toggleHeading() {
  editor.value?.chain().focus().toggleHeading({ level: 2 }).run();
}

function toggleBold() {
  editor.value?.chain().focus().toggleBold().run();
}

function toggleBulletList() {
  editor.value?.chain().focus().toggleBulletList().run();
}

function toggleOrderedList() {
  editor.value?.chain().focus().toggleOrderedList().run();
}

function openBodyImagePicker() {
  if (props.uploadingBodyImage || isImageLimitReached.value) {
    return;
  }
  fileInputRef.value?.click();
}

async function handleBodyImageChange(event: Event) {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = '';
  if (!file) {
    return;
  }

  localNotice.value = null;
  const uploaded = await props.uploadBodyImage(file);
  if (!uploaded || !editor.value) {
    return;
  }

  editor.value
    .chain()
    .focus()
    .insertContent({
      type: 'image',
      attrs: {
        src: uploaded.content_url,
        file_id: uploaded.id,
        alt: file.name || '상품 상세 이미지',
      },
    })
    .run();
}
</script>

<template>
  <section class="wm-desc-step" data-testid="product-description-step">
    <header class="wm-desc-step__header">
      <div class="wm-desc-step__title-row">
        <label class="wm-desc-step__label">상품 상세설명 <span aria-hidden="true">*</span></label>
        <span class="wm-desc-step__separate-badge" data-testid="body-gallery-separation">
          갤러리 {{ galleryCount }}/{{ MAX_GALLERY_IMAGES }}장과 별도
        </span>
      </div>
      <p class="wm-desc-step__hint">
        텍스트·소제목·굵게·목록·본문 이미지만 허용되며, 외부 이미지 URL이나 스크립트는 표시되지
        않아요.
      </p>
    </header>

    <div v-if="error" class="wm-desc-step__error" role="alert" data-testid="description-error">
      {{ error }}
    </div>

    <div
      v-else-if="localNotice"
      class="wm-desc-step__notice"
      role="status"
      data-testid="description-notice"
    >
      {{ localNotice }}
    </div>

    <div class="wm-desc-editor">
      <div class="wm-desc-toolbar" role="toolbar" aria-label="상세설명 서식 도구">
        <button
          type="button"
          class="wm-desc-toolbar__btn"
          :class="{ 'wm-desc-toolbar__btn--active': editor?.isActive('paragraph') }"
          data-testid="toolbar-paragraph"
          @click="setParagraph"
        >
          본문
        </button>
        <button
          type="button"
          class="wm-desc-toolbar__btn"
          :class="{ 'wm-desc-toolbar__btn--active': editor?.isActive('heading', { level: 2 }) }"
          data-testid="toolbar-heading"
          @click="toggleHeading"
        >
          소제목
        </button>
        <button
          type="button"
          class="wm-desc-toolbar__btn"
          :class="{ 'wm-desc-toolbar__btn--active': editor?.isActive('bold') }"
          data-testid="toolbar-bold"
          @click="toggleBold"
        >
          굵게
        </button>
        <button
          type="button"
          class="wm-desc-toolbar__btn"
          :class="{ 'wm-desc-toolbar__btn--active': editor?.isActive('bulletList') }"
          data-testid="toolbar-bullet-list"
          @click="toggleBulletList"
        >
          목록
        </button>
        <button
          type="button"
          class="wm-desc-toolbar__btn"
          :class="{ 'wm-desc-toolbar__btn--active': editor?.isActive('orderedList') }"
          data-testid="toolbar-ordered-list"
          @click="toggleOrderedList"
        >
          번호 목록
        </button>
        <button
          type="button"
          class="wm-desc-toolbar__btn"
          :disabled="uploadingBodyImage || isImageLimitReached"
          data-testid="toolbar-image"
          @click="openBodyImagePicker"
        >
          이미지
        </button>
      </div>

      <EditorContent :editor="editor" class="wm-desc-editor__surface" />

      <div class="wm-desc-editor__status">
        <span
          :class="{ 'wm-desc-editor__stat--error': isByteLimitExceeded }"
          data-testid="description-byte-stat"
        >
          본문 용량 {{ formatByteSize(stats.byteSize) }} / 1MiB
        </span>
        <span
          :class="{ 'wm-desc-editor__stat--error': isImageLimitExceeded }"
          data-testid="description-image-stat"
        >
          본문 이미지 {{ stats.imageNodeCount }} / {{ MAX_DESCRIPTION_IMAGE_NODES }}개
        </span>
      </div>
    </div>

    <input
      ref="fileInputRef"
      type="file"
      accept="image/jpeg,image/png"
      class="wm-desc-step__file-input"
      aria-label="상세설명 본문 이미지 파일 선택"
      data-testid="body-image-file-input"
      @change="handleBodyImageChange"
    />

    <div class="wm-desc-step__actions">
      <UiButton
        type="button"
        variant="outlined"
        tone="neutral"
        size="medium"
        full-width
        :loading="uploadingBodyImage"
        :disabled="isImageLimitReached"
        data-testid="attach-body-image-button"
        @click="openBodyImagePicker"
      >
        {{ uploadingBodyImage ? '본문 이미지 업로드 중...' : '+ 본문 이미지 첨부' }}
      </UiButton>
      <UiButton
        type="button"
        variant="outlined"
        tone="brand"
        size="medium"
        full-width
        data-testid="open-mobile-preview-button"
        @click="emit('openPreview')"
      >
        모바일 미리보기
      </UiButton>
    </div>

    <p class="wm-desc-step__policy">
      본문 이미지는 JPEG·PNG 5MiB 이하, 최대 {{ MAX_DESCRIPTION_IMAGE_NODES }}개까지 본인이 업로드한
      본문 용도 파일만 첨부할 수 있어요.
    </p>
  </section>
</template>

<style scoped>
.wm-desc-step {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-desc-step__header {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-desc-step__title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-desc-step__label {
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-desc-step__separate-badge {
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  font-weight: 600;
  color: var(--wm-color-sub);
  background-color: var(--wm-color-soft);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-full);
  padding: 2px 10px;
}

.wm-desc-step__hint,
.wm-desc-step__policy {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-desc-step__error {
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-error);
  background-color: var(--wm-color-error-surface);
  color: var(--wm-color-error);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
}

.wm-desc-step__notice {
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-brand-primary);
  background-color: var(--wm-color-brand-surface);
  color: var(--wm-color-ink);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
}

.wm-desc-editor {
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-white);
  overflow: hidden;
}

.wm-desc-toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: var(--wm-space-1);
  padding: var(--wm-space-2);
  border-bottom: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-soft);
}

.wm-desc-toolbar__btn {
  min-height: 36px;
  padding: 0 var(--wm-space-3);
  border-radius: var(--wm-radius-sm);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-white);
  color: var(--wm-color-ink);
  font-size: var(--wm-text-caption-size);
  font-weight: 600;
  cursor: pointer;
}

.wm-desc-toolbar__btn--active {
  border-color: var(--wm-color-brand-primary);
  background-color: var(--wm-color-brand-surface);
}

.wm-desc-toolbar__btn:disabled {
  background-color: var(--wm-color-gray);
  color: var(--wm-color-muted);
  cursor: not-allowed;
}

.wm-desc-toolbar__btn:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-desc-editor__surface {
  min-height: 220px;
}

.wm-desc-editor__surface :deep(.wm-desc-editor__prose) {
  min-height: 220px;
  padding: var(--wm-space-4);
  outline: none;
  color: var(--wm-color-ink);
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  word-break: keep-all;
}

.wm-desc-editor__surface :deep(.wm-desc-editor__prose p) {
  margin: 0 0 var(--wm-space-2);
}

.wm-desc-editor__surface :deep(.wm-desc-editor__prose h2) {
  margin: var(--wm-space-2) 0;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
}

.wm-desc-editor__surface :deep(.wm-desc-editor__prose ul),
.wm-desc-editor__surface :deep(.wm-desc-editor__prose ol) {
  margin: 0 0 var(--wm-space-2);
  padding-left: var(--wm-space-5);
}

.wm-desc-editor__surface :deep(.wm-desc-editor__prose img) {
  max-width: 100%;
  height: auto;
  border-radius: var(--wm-radius-card);
  display: block;
  margin: var(--wm-space-2) 0;
}

.wm-desc-editor__status {
  display: flex;
  justify-content: space-between;
  gap: var(--wm-space-2);
  padding: var(--wm-space-2) var(--wm-space-3);
  border-top: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-soft);
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-desc-editor__stat--error {
  color: var(--wm-color-error);
  font-weight: 700;
}

.wm-desc-step__file-input {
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

.wm-desc-step__actions {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: var(--wm-space-2);
}
</style>
