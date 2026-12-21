import { mount } from '@vue/test-utils';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import UiToast from './UiToast.vue';

describe('UiToast', () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('renders message with variant semantics and auto-dismisses after duration', async () => {
    const wrapper = mount(UiToast, {
      props: {
        open: true,
        message: '저장이 완료되었어요.',
        variant: 'positive',
        duration: 2000,
        teleport: false,
      },
    });

    const toast = wrapper.get('.wm-toast');
    expect(toast.text()).toContain('저장이 완료되었어요.');
    expect(toast.attributes('role')).toBe('status');
    expect(toast.attributes('aria-live')).toBe('polite');
    expect(toast.attributes('data-variant')).toBe('positive');
    expect(wrapper.find('.wm-toast__icon').exists()).toBe(true);

    vi.advanceTimersByTime(1999);
    expect(wrapper.emitted('update:open')).toBeUndefined();

    vi.advanceTimersByTime(1);
    expect(wrapper.emitted('close')?.[0]).toEqual(['timeout']);
    expect(wrapper.emitted('update:open')?.[0]).toEqual([false]);

    wrapper.unmount();
  });

  it('uses alert/assertive for negative variant and supports disabling leadingIcon and auto-dismiss', async () => {
    const wrapper = mount(UiToast, {
      props: {
        open: true,
        message: '요청을 처리하지 못했어요.',
        variant: 'negative',
        leadingIcon: false,
        duration: 0,
        teleport: false,
      },
    });

    const toast = wrapper.get('.wm-toast');
    expect(toast.attributes('role')).toBe('alert');
    expect(toast.attributes('aria-live')).toBe('assertive');
    expect(wrapper.find('.wm-toast__icon').exists()).toBe(false);

    vi.advanceTimersByTime(10000);
    expect(wrapper.emitted('update:open')).toBeUndefined();

    wrapper.unmount();
  });

  it('exposes manual dismiss callback via action slot', async () => {
    const customWrapper = mount({
      components: { UiToast },
      template: `
        <UiToast :open="true" message="예약이 취소되었어요." :duration="0" :teleport="false" @close="onClose" @update:open="onOpen">
          <template #action="{ dismiss }">
            <button type="button" data-testid="toast-dismiss" @click="dismiss">닫기</button>
          </template>
        </UiToast>
      `,
      setup() {
        const onClose = vi.fn();
        const onOpen = vi.fn();
        return { onClose, onOpen };
      },
    });

    await customWrapper.get('[data-testid="toast-dismiss"]').trigger('click');
    expect(customWrapper.vm.onClose).toHaveBeenCalledWith('manual');
    expect(customWrapper.vm.onOpen).toHaveBeenCalledWith(false);
    customWrapper.unmount();
  });
});
