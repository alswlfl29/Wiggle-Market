import { mount } from '@vue/test-utils';
import { nextTick } from 'vue';
import { afterEach, describe, expect, it } from 'vitest';
import UiDialog from './UiDialog.vue';

describe('UiDialog', () => {
  afterEach(() => {
    document.body.innerHTML = '';
    document.body.style.overflow = '';
  });

  it('renders confirm dialog and emits confirm and cancel events', async () => {
    const wrapper = mount(UiDialog, {
      attachTo: document.body,
      props: {
        open: true,
        title: '답변을 삭제할까요?',
        description: '삭제하면 해당 문의는 답변 대기로 바뀌어요.',
        confirmLabel: '답변 삭제',
        cancelLabel: '돌아가기',
        confirmTone: 'danger',
        teleport: false,
      },
    });
    await nextTick();

    const buttons = wrapper.findAll('.wm-dialog__actions button');
    expect(buttons).toHaveLength(2);
    expect(buttons[0].text()).toBe('돌아가기');
    expect(buttons[1].text()).toBe('답변 삭제');

    await buttons[1].trigger('click');
    expect(wrapper.emitted('confirm')).toHaveLength(1);

    await buttons[0].trigger('click');
    expect(wrapper.emitted('cancel')).toHaveLength(1);
    expect(wrapper.emitted('close')?.[0]).toEqual(['cancel']);
    expect(wrapper.emitted('update:open')?.[0]).toEqual([false]);

    wrapper.unmount();
  });

  it('renders single action in alert variant', async () => {
    const wrapper = mount(UiDialog, {
      attachTo: document.body,
      props: {
        open: true,
        title: '안내',
        description: '요청이 완료되었어요.',
        variant: 'alert',
        teleport: false,
      },
    });
    await nextTick();

    const buttons = wrapper.findAll('.wm-dialog__actions button');
    expect(buttons).toHaveLength(1);
    expect(buttons[0].text()).toBe('확인');

    wrapper.unmount();
  });

  it('prevents duplicate confirm clicks and blocks cancel/close when loading', async () => {
    const wrapper = mount(UiDialog, {
      attachTo: document.body,
      props: {
        open: true,
        title: '주문을 취소할까요?',
        description: '배송비를 포함한 전액이 취소됩니다.',
        confirmLabel: '전체 취소',
        loading: true,
        teleport: false,
      },
    });
    await nextTick();

    const buttons = wrapper.findAll('.wm-dialog__actions button');
    const cancelBtn = buttons[0];
    const confirmBtn = buttons[1];

    expect(confirmBtn.attributes('aria-busy')).toBe('true');
    expect(confirmBtn.text()).toContain('확인 중');
    expect(cancelBtn.attributes('disabled')).toBeDefined();

    await confirmBtn.trigger('click');
    await confirmBtn.trigger('click');
    await cancelBtn.trigger('click');

    expect(wrapper.emitted('confirm')).toBeUndefined();
    expect(wrapper.emitted('cancel')).toBeUndefined();
    expect(wrapper.emitted('update:open')).toBeUndefined();

    wrapper.unmount();
  });
});
