<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { UiButton, UiStateView } from '../components/ui';
import { useAuthSession } from '../features/auth/composables/useAuthSession';
import { fetchSellerSaleContext } from '../features/seller/api/sellerSaleApi';
import SellerSaleCard from '../features/seller/components/SellerSaleCard.vue';
import { sellerListReturnTo } from '../features/seller/utils/sellerListQuery';
import { sellerListError } from '../features/seller/utils/sellerListError';
const route = useRoute();
const router = useRouter();
const { currentMember } = useAuthSession();
const kind = computed(() => (route.name === 'seller-sale-orders' ? 'orders' : 'questions'));
const label = computed(() => (kind.value === 'orders' ? '주문' : 'Q&A'));
const returnTo = computed(() => sellerListReturnTo(route.query.return_to, kind.value));
const data = ref<Awaited<ReturnType<typeof fetchSellerSaleContext>> | null>(null);
const error = ref<ReturnType<typeof sellerListError> | null>(null);
const loading = ref(true);
let active: AbortController | null = null;
async function load() {
  active?.abort();
  const controller = new AbortController();
  active = controller;
  loading.value = true;
  data.value = null;
  error.value = null;
  try {
    const result = await fetchSellerSaleContext(
      String(route.params.saleId),
      kind.value,
      controller.signal,
    );
    if (!controller.signal.aborted) data.value = result;
  } catch (cause) {
    if (!controller.signal.aborted) error.value = sellerListError(cause);
  } finally {
    if (active === controller) {
      loading.value = false;
      active = null;
    }
  }
}
function goBack() {
  if (window.history.state?.back === returnTo.value) router.back();
  else void router.push(returnTo.value);
}
function errorAction() {
  if (error.value?.status === 401)
    void router.push({ path: '/seller/login', query: { redirect: route.fullPath } });
  else if (error.value?.status === 403) void router.push('/');
  else if (error.value?.status === 404) goBack();
  else void load();
}
watch(
  () => [route.params.saleId, kind.value],
  () => {
    void load();
  },
  { immediate: true },
);
watch(currentMember, () => {
  void load();
});
onBeforeUnmount(() => active?.abort());
</script>
<template>
  <section class="seller-sale-entry">
    <h1>이 판매글의 {{ label }}</h1>
    <UiButton variant="text" size="small" @click="goBack">판매글 목록으로</UiButton>
    <UiStateView v-if="loading" state="loading" title="판매글을 확인하는 중" />
    <UiStateView v-else-if="error" v-bind="error" @action="errorAction" />
    <template v-else-if="data">
      <SellerSaleCard :sale="data.sale" />
      <p role="status">{{ label }} {{ data.count }}건</p>
      <UiStateView
        v-if="data.count === 0"
        state="empty"
        :title="`이 판매글의 ${label === '주문' ? '주문이' : '문의가'} 아직 없어요`"
        description="선택한 판매글의 내역만 확인할 수 있어요."
        action-label="판매글 목록으로"
        @action="goBack"
      />
      <p v-else class="seller-sale-entry__notice">{{ label }} 목록 화면을 준비 중이에요.</p>
    </template>
  </section>
</template>
<style scoped>
.seller-sale-entry {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: var(--wm-space-4);
}
h1 {
  margin: 0;
  font-weight: 700;
  font-size: var(--wm-text-h1-size);
  line-height: var(--wm-text-h1-line);
}
p {
  margin: 0;
}
.seller-sale-entry__notice {
  color: var(--wm-color-sub);
  font-size: var(--wm-text-body-size);
}
</style>
