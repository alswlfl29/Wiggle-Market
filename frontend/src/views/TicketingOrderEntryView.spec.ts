import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  releaseOrderReservation,
  releaseOrderReservationKeepalive,
} from '../features/ticketing/api/orderReservationApi';
import {
  clearActiveOrderReservation,
  setActiveOrderReservation,
} from '../features/ticketing/store/orderReservationStore';
import TicketingOrderEntryView from './TicketingOrderEntryView.vue';

vi.mock('../features/ticketing/api/orderReservationApi', () => ({
  createOrderReservation: vi.fn(),
  releaseOrderReservation: vi.fn(),
  releaseOrderReservationKeepalive: vi.fn(),
}));

const mockedRelease = vi.mocked(releaseOrderReservation);
const mockedReleaseKeepalive = vi.mocked(releaseOrderReservationKeepalive);

function seedReservation(expiresAt = '2099-12-14T01:30:00.000000Z', serverTime?: string) {
  setActiveOrderReservation(
    {
      id: '901',
      sale_id: '801',
      quantity: 2,
      state: 'HELD',
      created_at: '2099-12-14T01:00:00.000000Z',
      expires_at: expiresAt,
    },
    {
      id: '801',
      title: '아기 블록 기본 세트',
      unit_price: 24000,
      delivery_fee: 3000,
      per_member_limit: 2,
      remaining_quantity: 28,
      starts_at: '2099-12-14T01:00:00.000000Z',
      ends_at: '2099-12-14T09:00:00.000000Z',
      dispatch_notice: null,
    },
    serverTime ?? '2099-12-14T01:00:00.000000Z',
  );
}

async function mountOrderEntry(initialPath = '/ticketing/801/order') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      {
        path: '/ticketing/:id',
        name: 'ticketing-detail',
        component: { template: '<div>상세</div>' },
      },
      { path: '/ticketing/:id/order', name: 'ticketing-order', component: TicketingOrderEntryView },
      {
        path: '/ticketing/:id/order/confirm',
        name: 'ticketing-order-confirm',
        component: { template: '<div>주문 확인</div>' },
      },
    ],
  });

  await router.push(initialPath);
  await router.isReady();

  const wrapper = mount(
    { template: '<router-view />' },
    {
      global: { plugins: [router] },
      attachTo: document.body,
    },
  );
  await flushPromises();
  return { wrapper, router };
}

describe('TicketingOrderEntryView', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    clearActiveOrderReservation();
  });

  afterEach(() => {
    document.body.innerHTML = '';
    clearActiveOrderReservation();
  });

  it('displays reservation ID, expiration deadline, and total amount when HELD reservation exists', async () => {
    seedReservation();
    const { wrapper } = await mountOrderEntry();

    expect(wrapper.get('[data-testid="reservation-id"]').text()).toBe('901');
    expect(wrapper.get('[data-testid="reservation-expires-at"]').text()).toContain('연장 불가');
    expect(wrapper.get('[data-testid="reservation-total"]').text()).toContain('51,000원');
    expect(wrapper.get('[data-testid="reservation-countdown"]').text()).toContain('30:00');

    wrapper.unmount();
  });

  it('prompts on leave, keeps HELD on cancel, and calls ORDER-11 release on confirm', async () => {
    seedReservation();
    mockedRelease.mockResolvedValue({
      id: '901',
      sale_id: '801',
      quantity: 2,
      state: 'RELEASED',
      created_at: '2099-12-14T01:00:00.000000Z',
      expires_at: '2099-12-14T01:30:00.000000Z',
    });

    const { wrapper, router } = await mountOrderEntry();

    // 수량 변경하기 클릭 → 이탈 확인 다이얼로그 표시
    await wrapper.get('[data-testid="change-quantity-btn"]').trigger('click');
    await flushPromises();

    expect(router.currentRoute.value.path).toBe('/ticketing/801/order');
    expect(document.body.textContent).toContain('배송지 입력을 나가시겠어요?');
    expect(mockedRelease).not.toHaveBeenCalled();

    // 취소(계속 진행하기) → B04 유지, ORDER-11 미호출
    const cancelBtn = Array.from(document.body.querySelectorAll('button')).find((b) =>
      b.textContent?.includes('계속 진행하기'),
    )!;
    cancelBtn.click();
    await flushPromises();
    expect(router.currentRoute.value.path).toBe('/ticketing/801/order');
    expect(mockedRelease).not.toHaveBeenCalled();

    // 다시 이탈 시도 → 확인(나가고 재고 해제) → ORDER-11 호출 후 복귀
    await wrapper.get('[data-testid="change-quantity-btn"]').trigger('click');
    await flushPromises();

    const confirmBtn = Array.from(document.body.querySelectorAll('button')).find((b) =>
      b.textContent?.includes('나가고 재고 해제'),
    )!;
    confirmBtn.click();
    await flushPromises();

    expect(mockedRelease).toHaveBeenCalledWith('901');
    expect(router.currentRoute.value.fullPath).toBe('/ticketing/801?openQuantity=1');

    wrapper.unmount();
  });

  it('allows B04 -> B05 transition without releasing HELD reservation', async () => {
    seedReservation();
    const { wrapper, router } = await mountOrderEntry();

    await router.push('/ticketing/801/order/confirm');
    await flushPromises();

    expect(router.currentRoute.value.name).toBe('ticketing-order-confirm');
    expect(mockedRelease).not.toHaveBeenCalled();

    wrapper.unmount();
  });

  it('shows expired banner with no extension option when deadline has passed', async () => {
    seedReservation('2026-12-14T01:30:00.000000Z', '2026-12-14T01:31:00.000000Z');
    const { wrapper, router } = await mountOrderEntry();

    expect(wrapper.find('[data-testid="reservation-expired-banner"]').exists()).toBe(true);
    expect(wrapper.text()).toContain('기한은 연장되지 않으며');
    expect(wrapper.text()).not.toContain('기한 연장');

    await wrapper.get('[data-testid="expired-back-to-detail"]').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.path).toBe('/ticketing/801');
    expect(mockedRelease).not.toHaveBeenCalled();

    wrapper.unmount();
  });

  it('triggers keepalive release on pagehide when HELD reservation is active', async () => {
    seedReservation();
    const { wrapper } = await mountOrderEntry();

    window.dispatchEvent(new Event('pagehide'));
    expect(mockedReleaseKeepalive).toHaveBeenCalledWith('901');

    wrapper.unmount();
  });

  it('renders missing state when entering B04 without an active reservation', async () => {
    const { wrapper } = await mountOrderEntry();

    expect(wrapper.find('[data-testid="order-entry-missing"]').exists()).toBe(true);
    expect(wrapper.text()).toContain('확보된 재고가 없어요');

    wrapper.unmount();
  });
});
