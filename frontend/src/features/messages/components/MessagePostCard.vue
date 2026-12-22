<script setup lang="ts">
import { computed } from 'vue';
import { UiBadge } from '../../../components/ui';
import { getTradeStatusBadge, isSafeTradeImageUrl } from '../../trade/utils/tradeDetailState';
import type { MyTradePostItem } from '../types';
import { formatMessageTradePrice, formatNewMessageBadge } from '../utils/messageListState';

const props = defineProps<{
  post: MyTradePostItem;
}>();

const emit = defineEmits<{
  select: [post: MyTradePostItem];
}>();

const thumbnailUrl = computed(() => {
  const url = props.post.representative_image?.content_url;
  return isSafeTradeImageUrl(url) ? url : null;
});

const statusBadge = computed(() => getTradeStatusBadge(props.post.status));
const priceLabel = computed(() => formatMessageTradePrice(props.post.trade_type, props.post.price));
const conversationCount = computed(() => Math.max(0, props.post.conversation_count ?? 0));
const newMessageCount = computed(() => Math.max(0, props.post.new_message_count ?? 0));
const newMessageBadge = computed(() => formatNewMessageBadge(newMessageCount.value));
</script>

<template>
  <button
    type="button"
    class="wm-msg-post-card"
    :data-testid="`message-post-card-${post.id}`"
    @click="emit('select', post)"
  >
    <div class="wm-msg-post-card__thumb" aria-hidden="true">
      <img
        v-if="thumbnailUrl"
        :src="thumbnailUrl"
        :alt="`${post.title} 대표 이미지`"
        class="wm-msg-post-card__img"
        loading="lazy"
      />
      <span v-else class="wm-msg-post-card__placeholder">사진 없음</span>
    </div>

    <div class="wm-msg-post-card__body">
      <div class="wm-msg-post-card__top">
        <p class="wm-msg-post-card__title">{{ post.title }}</p>
        <UiBadge
          :label="statusBadge.label"
          :tone="statusBadge.tone"
          :variant="statusBadge.variant"
          size="small"
        />
      </div>

      <div class="wm-msg-post-card__meta">
        <span>대화 {{ conversationCount }}개</span>
        <span
          v-if="newMessageBadge"
          class="wm-msg-post-card__unread"
          :data-testid="`post-unread-${post.id}`"
        >
          새 쪽지 {{ newMessageBadge }}
        </span>
      </div>

      <p class="wm-msg-post-card__price">{{ priceLabel }}</p>
    </div>

    <span class="wm-msg-post-card__chevron" aria-hidden="true">›</span>
  </button>
</template>

<style scoped>
.wm-msg-post-card {
  display: flex;
  align-items: center;
  gap: var(--wm-space-3);
  width: 100%;
  min-height: 88px;
  padding: var(--wm-space-3);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-white);
  text-align: left;
  cursor: pointer;
  transition:
    background-color 0.15s ease,
    border-color 0.15s ease;
}

.wm-msg-post-card:hover {
  background-color: var(--wm-color-soft);
}

.wm-msg-post-card:active {
  background-color: var(--wm-color-gray);
}

.wm-msg-post-card:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-msg-post-card__thumb {
  flex: 0 0 64px;
  width: 64px;
  height: 64px;
  border-radius: var(--wm-radius-sm);
  overflow: hidden;
  background-color: var(--wm-color-gray);
  display: flex;
  align-items: center;
  justify-content: center;
}

.wm-msg-post-card__img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.wm-msg-post-card__placeholder {
  font-size: 11px;
  color: var(--wm-color-muted);
}

.wm-msg-post-card__body {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.wm-msg-post-card__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-msg-post-card__title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-ink);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.wm-msg-post-card__meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--wm-space-2);
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-msg-post-card__unread {
  font-weight: 700;
  color: var(--wm-color-delay);
}

.wm-msg-post-card__price {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-msg-post-card__chevron {
  flex: 0 0 auto;
  font-size: 20px;
  line-height: 1;
  color: var(--wm-color-muted);
}
</style>
