import { computed, reactive, ref } from 'vue';
import { createOrder, fetchOrderByRequestId } from '../api/orderApi';
import type { BuyerOrderAddress, CreateOrderRequest, OrderResult } from '../types';
import { isApiError } from '../../../types/apiError';
import { generateClientRequestId } from '../../ticketing/utils/reservationPolicy';

// 배송지·연락처는 메모리에만 두고 B04 ↔ B05에서 공유한다.
const drafts = new Map<string, ReturnType<typeof newDraft>>();
function newDraft() {
  return reactive({
    address: {
      recipient_name: '',
      phone: '',
      postal_code: '',
      road_address: '',
      detail_address: '',
      delivery_request: '',
    },
    agreed: false,
    requestId: '',
    pending: null as CreateOrderRequest | null,
    uncertain: false,
  });
}
export function clearAllCheckoutDrafts() {
  for (const draft of drafts.values()) {
    Object.assign(draft, newDraft());
  }
  drafts.clear();
}
const key = (id: string) => `wm:order-request:${id}`;
export function clearCheckoutDraft(id: string) {
  drafts.delete(id);
  try {
    sessionStorage.removeItem(key(id));
  } catch {
    /* 메모리 상태로 계속 진행 */
  }
}

export function useOrderCheckout(
  reservationId: string,
  onResult: (result: OrderResult) => Promise<void>,
) {
  let draft = drafts.get(reservationId);
  if (!draft) {
    draft = newDraft();
    try {
      const saved = sessionStorage.getItem(key(reservationId));
      if (saved && /^[0-9a-f-]{36}$/i.test(saved)) {
        draft.requestId = saved;
        draft.uncertain = true;
      }
    } catch {
      /* 저장 불가 시 메모리 상태만 사용 */
    }
    drafts.set(reservationId, draft);
  }
  const state = draft;
  const busy = ref(false);
  const error = ref('');
  const fields = ref<Record<string, string>>({});
  const blocked = ref(false);
  const address = computed<BuyerOrderAddress>(() => ({
    recipient_name: state.address.recipient_name.trim(),
    phone: state.address.phone.replace(/[\s-]/g, ''),
    postal_code: state.address.postal_code.trim(),
    road_address: state.address.road_address.trim(),
    detail_address: state.address.detail_address.trim() || null,
    delivery_request: state.address.delivery_request.trim() || null,
  }));
  const validation = computed(() => {
    const a = address.value;
    const errors: Record<string, string> = {};
    if (!a.recipient_name || [...a.recipient_name].length > 100)
      errors.recipient_name = '받는 분 이름을 1~100자로 입력해 주세요.';
    if (!/^[0-9]{9,11}$/.test(a.phone)) errors.phone = '연락처를 숫자 9~11자리로 입력해 주세요.';
    if (!/^[0-9]{5}$/.test(a.postal_code))
      errors.postal_code = '주소 검색으로 우편번호를 선택해 주세요.';
    if (!a.road_address || [...a.road_address].length > 200)
      errors.road_address = '도로명 주소를 선택해 주세요.';
    if ([...(a.detail_address ?? '')].length > 200)
      errors.detail_address = '상세 주소는 200자 이하로 입력해 주세요.';
    if ([...(a.delivery_request ?? '')].length > 500)
      errors.delivery_request = '요청사항은 500자 이하로 입력해 주세요.';
    return errors;
  });
  const valid = computed(() => Object.keys(validation.value).length === 0);
  function validate() {
    fields.value = validation.value;
    return valid.value;
  }
  function fail(cause: unknown) {
    if (isApiError(cause)) {
      fields.value = Object.fromEntries(
        cause.fields.map((f) => [f.field.replace(/^address\./, ''), f.message]),
      );
      if (
        [
          'RESERVATION_EXPIRED',
          'RESERVATION_NOT_AVAILABLE',
          'RESERVATION_MISMATCH',
          'RESOURCE_NOT_FOUND',
          'PAYMENT_AMOUNT_MISMATCH',
        ].includes(cause.code)
      )
        blocked.value = true;
      error.value =
        cause.status === 401
          ? '로그인이 만료됐어요. 입력을 확인한 뒤 다시 로그인해 주세요.'
          : cause.message;
    } else error.value = '주문 결과를 확인하지 못했어요. 기존 주문 확인을 눌러 주세요.';
  }
  async function recover() {
    if (busy.value || !state.requestId) return;
    busy.value = true;
    error.value = '';
    try {
      const result = await fetchOrderByRequestId(state.requestId);
      await onResult(result);
    } catch (cause) {
      if (isApiError(cause) && cause.code === 'ORDER_REQUEST_NOT_FOUND') {
        // 조회 실패만으로 자동 생성하지 않는다. 사용자가 같은 UUID로 재요청한다.
        state.uncertain = false;
        error.value =
          '기존 주문이 아직 조회되지 않아요. 입력을 확인한 뒤 같은 요청으로 다시 제출할 수 있어요.';
      } else fail(cause);
    } finally {
      busy.value = false;
    }
  }
  async function submit(saleId: string, quantity: number, active: boolean) {
    if (busy.value) return;
    if (state.uncertain) {
      await recover();
      return;
    }
    if (!active || blocked.value || !validate() || !state.agreed) return;
    if (!state.requestId) state.requestId = generateClientRequestId();
    // 결과 유실 중에는 최초 전송 입력을 고정한다.
    state.pending ??= {
      client_request_id: state.requestId,
      reservation_id: reservationId,
      sale_id: saleId,
      quantity,
      address: { ...address.value },
      order_agreed: true,
    };
    state.uncertain = true;
    try {
      sessionStorage.setItem(key(reservationId), state.requestId);
    } catch {
      /* 메모리 유지 */
    }
    busy.value = true;
    error.value = '';
    try {
      await onResult(await createOrder(state.pending));
      state.uncertain = false;
      state.pending = null;
    } catch (cause) {
      if (
        isApiError(cause) &&
        cause.kind === 'api' &&
        cause.status !== null &&
        cause.status < 500 &&
        cause.code !== 'IDEMPOTENCY_CONFLICT' &&
        cause.code !== 'RESERVATION_NOT_AVAILABLE'
      ) {
        state.uncertain = false;
        state.pending = null;
      }
      fail(cause);
    } finally {
      busy.value = false;
    }
    if (state.uncertain && !blocked.value) await recover();
  }
  return { state, busy, error, fields, blocked, valid, validate, submit, recover };
}
