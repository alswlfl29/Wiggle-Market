<script lang="ts">
import { defineComponent, h, reactive, type PropType, type VNode } from 'vue';
import type { DescriptionDocNode, DescriptionMark } from '../types';
import { isInternalFileImageUrl, isSafeHttpUrl } from '../utils/formatters';

function applyMarks(content: string | VNode, marks?: DescriptionMark[]): string | VNode {
  if (!marks || marks.length === 0) {
    return content;
  }
  return marks.reduce<string | VNode>((acc, mark) => {
    switch (mark.type) {
      case 'bold':
        return h('strong', null, [acc]);
      case 'italic':
        return h('em', null, [acc]);
      case 'underline':
        return h('u', null, [acc]);
      case 'strike':
        return h('s', null, [acc]);
      case 'link': {
        const href = typeof mark.attrs?.href === 'string' ? mark.attrs.href.trim() : '';
        if (!isSafeHttpUrl(href)) {
          return acc;
        }
        return h(
          'a',
          {
            href,
            target: '_blank',
            rel: 'noopener noreferrer',
            class: 'wm-safe-doc__link',
          },
          [acc],
        );
      }
      default:
        return acc;
    }
  }, content);
}

export default defineComponent({
  name: 'SafeDescriptionDoc',
  props: {
    doc: {
      type: Object as PropType<DescriptionDocNode | null | undefined>,
      default: null,
    },
  },
  setup(props) {
    const failedImages = reactive<Record<string, boolean>>({});

    function renderNode(node: DescriptionDocNode, key: string): VNode | string | null {
      if (!node || typeof node.type !== 'string') {
        return null;
      }

      const renderChildren = () =>
        (node.content ?? [])
          .map((child, idx) => renderNode(child, `${key}-${idx}`))
          .filter((child): child is VNode | string => child !== null);

      switch (node.type) {
        case 'doc':
          return h('div', { class: 'wm-safe-doc__body' }, renderChildren());
        case 'paragraph': {
          const children = renderChildren();
          return h(
            'p',
            { key, class: 'wm-safe-doc__p' },
            children.length > 0 ? children : [h('br')],
          );
        }
        case 'heading': {
          const rawLevel = Number(node.attrs?.level ?? 2);
          const safeLevel = Math.min(Math.max(rawLevel, 1), 3);
          const tag = `h${safeLevel + 2}`;
          return h(
            tag,
            { key, class: `wm-safe-doc__h wm-safe-doc__h--${safeLevel}` },
            renderChildren(),
          );
        }
        case 'bulletList':
          return h(
            'ul',
            { key, class: 'wm-safe-doc__list wm-safe-doc__list--ul' },
            renderChildren(),
          );
        case 'orderedList':
          return h(
            'ol',
            { key, class: 'wm-safe-doc__list wm-safe-doc__list--ol' },
            renderChildren(),
          );
        case 'listItem':
          return h('li', { key, class: 'wm-safe-doc__list-item' }, renderChildren());
        case 'blockquote':
          return h('blockquote', { key, class: 'wm-safe-doc__quote' }, renderChildren());
        case 'horizontalRule':
          return h('hr', { key, class: 'wm-safe-doc__hr' });
        case 'hardBreak':
          return h('br', { key });
        case 'image': {
          const src = typeof node.attrs?.src === 'string' ? node.attrs.src.trim() : '';
          const alt = typeof node.attrs?.alt === 'string' ? node.attrs.alt : '상품 상세 이미지';
          if (failedImages[key] || !isInternalFileImageUrl(src)) {
            return h(
              'div',
              {
                key,
                class: 'wm-safe-doc__image-fallback',
                role: 'img',
                'aria-label': alt || '이미지를 불러올 수 없어요',
                'data-testid': 'doc-image-fallback',
              },
              '상세 설명 이미지를 불러올 수 없어요.',
            );
          }
          return h('img', {
            key,
            class: 'wm-safe-doc__image',
            src,
            alt,
            loading: 'lazy',
            onError: () => {
              failedImages[key] = true;
            },
          });
        }
        case 'text': {
          const text = typeof node.text === 'string' ? node.text : '';
          return applyMarks(text, node.marks);
        }
        default: {
          const children = renderChildren();
          return children.length > 0 ? h('div', { key }, children) : null;
        }
      }
    }

    return () => {
      const hasContent = Boolean(props.doc?.content && props.doc.content.length > 0);
      if (!props.doc || !hasContent) {
        return h(
          'p',
          { class: 'wm-safe-doc__empty', 'data-testid': 'safe-doc-empty' },
          '등록된 상품 상세 설명이 없어요.',
        );
      }
      return h('div', { class: 'wm-safe-doc', 'data-testid': 'safe-description-doc' }, [
        renderNode(props.doc, 'root'),
      ]);
    };
  },
});
</script>

<style scoped>
.wm-safe-doc {
  color: var(--wm-color-ink);
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  word-break: keep-all;
}

.wm-safe-doc__body {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-safe-doc__p {
  margin: 0;
  color: var(--wm-color-ink);
}

.wm-safe-doc__h {
  margin: var(--wm-space-2) 0 0;
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-safe-doc__h--1 {
  font-size: var(--wm-text-h2-size);
  line-height: var(--wm-text-h2-line);
}

.wm-safe-doc__h--2 {
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
}

.wm-safe-doc__h--3 {
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
}

.wm-safe-doc__list {
  margin: 0;
  padding-left: var(--wm-space-5);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-safe-doc__list--ul {
  list-style-type: disc;
}

.wm-safe-doc__list--ol {
  list-style-type: decimal;
}

.wm-safe-doc__list-item {
  color: var(--wm-color-ink);
}

.wm-safe-doc__quote {
  margin: 0;
  padding: var(--wm-space-3) var(--wm-space-4);
  border-left: 3px solid var(--wm-color-brand-primary);
  background-color: var(--wm-color-soft);
  border-radius: 0 var(--wm-radius-sm) var(--wm-radius-sm) 0;
  color: var(--wm-color-sub);
}

.wm-safe-doc__hr {
  margin: var(--wm-space-2) 0;
  border: 0;
  border-top: 1px solid var(--wm-color-line);
}

.wm-safe-doc__link {
  color: var(--wm-color-action);
  text-decoration: underline;
  word-break: break-all;
}

.wm-safe-doc__link:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-safe-doc__image {
  width: 100%;
  height: auto;
  border-radius: var(--wm-radius-card);
  display: block;
}

.wm-safe-doc__image-fallback {
  padding: var(--wm-space-5) var(--wm-space-4);
  border: 1px dashed var(--wm-color-line);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-gray);
  color: var(--wm-color-sub);
  font-size: var(--wm-text-label-size);
  text-align: center;
}

.wm-safe-doc__empty {
  margin: 0;
  padding: var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-soft);
  color: var(--wm-color-sub);
  font-size: var(--wm-text-label-size);
}
</style>
