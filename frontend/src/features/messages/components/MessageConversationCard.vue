<script setup lang="ts">
import { computed } from 'vue';
import { UiBadge } from '../../../components/ui';
import {
  formatTradeTimestamp,
  getTradeStatusBadge,
  isSafeTradeImageUrl,
} from '../../trade/utils/tradeDetailState';
import type { ConversationReservationScope, ConversationSummary } from '../types';
import {
  formatLastMessagePreview,
  formatMessageTradePrice,
  formatNewMessageBadge,
  getReservationBadgeLabel,
} from '../utils/messageListState';

const props = defineProps<{
  conversation: ConversationSummary;
  mode: 'author-post' | 'requester';
  reservationScope?: ConversationReservationScope;
}>();

const emit = defineEmits<{
  select: [conversation: ConversationSummary];
}>();

const thumbnailUrl = computed(() => {
  const url = props.conversation.post.representative_image?.content_url;
  return isSafeTradeImageUrl(url) ? url : null;
});

const statusBadge = computed(() => getTradeStatusBadge(props.conversation.post.status));
const reservationBadge = computed(() =>
  getReservationBadgeLabel(props.mode, props.conversation.post.status, props.reservationScope),
);
const priceLabel = computed(() =>
  formatMessageTradePrice(props.conversation.post.trade_type, props.conversation.post.price),
);
const previewText = computed(() => formatLastMessagePreview(props.conversation.last_message));
const timestampLabel = computed(() => formatTradeTimestamp(props.conversation.last_message_at));
const newMessageBadge = computed(() => formatNewMessageBadge(props.conversation.new_message_count));
</script>

<template>
  <button
    type="button"
    class="wm-msg-conv-card"
    :class="{ 'wm-msg-conv-card--priority': reservationScope === 'THIS_CONVERSATION' }"
    :data-testid="`conversation-card-${conversation.id}`"
    @click="emit('select', conversation)"
  >
    <div v-if="mode === 'requester'" class="wm-msg-conv-card__thumb" aria-hidden="true">
      <img
        v-if="thumbnailUrl"
        :src="thumbnailUrl"
        :alt="`${conversation.post.title} 대표 이미지`"
        class="wm-msg-conv-card__img"
        loading="lazy"
      />
      <span v-else class="wm-msg-conv-card__placeholder">사진 없음</span>
    </div>

    <div class="wm-msg-conv-card__body">
      <div class="wm-msg-conv-card__header">
        <div class="wm-msg-conv-card__title-group">
          <p class="wm-msg-conv-card__primary">
            {{
              mode === 'author-post' ? conversation.other_member.nickname : conversation.post.title
            }}
          </p>
          <UiBadge
            v-if="reservationBadge"
            :label="reservationBadge.label"
            :tone="reservationBadge.tone"
            variant="soft"
            size="small"
            :data-testid="`conversation-reservation-badge-${conversation.id}`"
          />
          <UiBadge
            v-if="mode === 'requester' && conversation.post.deleted"
            label="삭제된 글"
            tone="neutral"
            variant="soft"
            size="small"
          />
        </div>
        <span v-if="timestampLabel" class="wm-msg-conv-card__time">{{ timestampLabel }}</span>
      </div>

      <div v-if="mode === 'requester'" class="wm-msg-conv-card__sub-row">
        <span class="wm-msg-conv-card__partner">{{ conversation.other_member.nickname }}</span>
        <span class="wm-msg-conv-card__dot" aria-hidden="true">·</span>
        <span class="wm-msg-conv-card__price">{{ priceLabel }}</span>
        <UiBadge
          :label="statusBadge.label"
          :tone="statusBadge.tone"
          :variant="statusBadge.variant"
          size="small"
        />
      </div>

      <p class="wm-msg-conv-card__preview">{{ previewText }}</p>
    </div>

    <div class="wm-msg-conv-card__trailing">
      <span
        v-if="newMessageBadge"
        class="wm-msg-conv-card__unread"
        :aria-label="`새 쪽지 ${newMessageBadge}개`"
        :data-testid="`conversation-unread-${conversation.id}`"
      >
        {{ newMessageBadge }}
      </span>
      <span class="wm-msg-conv-card__chevron" aria-hidden="true">›</span>
    </div>
  </button>
</template>

<style scoped>
.wm-msg-conv-card {
  display: flex;
  align-items: center;
  gap: var(--wm-space-3);
  width: 100%;
  min-height: 76px;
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

.wm-msg-conv-card--priority {
  border-color: var(--wm-color-brand-primary);
  background-color: #fffdf5;
}

.wm-msg-conv-card:hover {
  background-color: var(--wm-color-soft);
}

.wm-msg-conv-card:active {
  background-color: var(--wm-color-gray);
}

.wm-msg-conv-card:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-msg-conv-card__thumb {
  flex: 0 0 56px;
  width: 56px;
  height: 56px;
  border-radius: var(--wm-radius-sm);
  overflow: hidden;
  background-color: var(--wm-color-gray);
  display: flex;
  align-items: center;
  justify-content: center;
}

.wm-msg-conv-card__img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.wm-msg-conv-card__placeholder {
  font-size: 11px;
  color: var(--wm-color-muted);
}

.wm-msg-conv-card__body {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.wm-msg-conv-card__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-msg-conv-card__title-group {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  flex-wrap: wrap;
}

.wm-msg-conv-card__primary {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 100%;
}

.wm-msg-conv-card__time {
  flex: 0 0 auto;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-muted);
}

.wm-msg-conv-card__sub-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-msg-conv-card__partner {
  font-weight: 600;
  color: var(--wm-color-ink);
}

.wm-msg-conv-card__dot {
  color: var(--wm-color-muted);
}

.wm-msg-conv-card__price {
  font-weight: 600;
  color: var(--wm-color-ink);
}

.wm-msg-conv-card__preview {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.wm-msg-conv-card__trailing {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  gap: 6px;
}

.wm-msg-conv-card__unread {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 22px;
  height: 22px;
  padding: 0 6px;
  border-radius: 999px;
  background-color: var(--wm-color-delay);
  color: var(--wm-color-white);
  font-size: 11px;
  font-weight: 700;
  line-height: 1;
}

.wm-msg-conv-card__chevron {
  font-size: 20px;
  line-height: 1;
  color: var(--wm-color-muted);
}
</style>
