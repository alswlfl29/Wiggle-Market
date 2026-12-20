import { mount } from '@vue/test-utils';
import { nextTick } from 'vue';
import { afterEach, describe, expect, it } from 'vitest';
import UiBottomSheet from './UiBottomSheet.vue';

describe('UiBottomSheet', () => {
  afterEach(() => {
    document.body.innerHTML = '';
    document.body.style.overflow = '';
  });

  it('supports quantity sheet content, focus movement, body scroll lock, and focus restoration', async () => {
    const openBtn = document.createElement('button');
    openBtn.textContent = '구매하기';
    document.body.appendChild(openBtn);
    openBtn.focus();

    const wrapper = mount(UiBottomSheet, {
      attachTo: document.body,
      props: {
        open: false,
        title: '구매 수량',
        description: '수량 선택 중에는 재고가 확보되지 않아요.',
        teleport: false,
      },
      slots: {
        default: '<div data-testid="qty-stepper"><button type="button">+</button></div>',
        footer: '<button type="button" data-testid="sheet-cta">배송지 입력하기</button>',
      },
    });

    await wrapper.setProps({ open: true });
    await nextTick();

    const dialog = wrapper.get('[role="dialog"]');
    expect(dialog.attributes('aria-modal')).toBe('true');
    expect(document.body.style.overflow).toBe('hidden');
    expect(dialog.element.contains(document.activeElement)).toBe(true);
    expect(wrapper.get('[data-testid="wm-sheet-body"]').text()).toContain(
      '수량 선택 중에는 재고가 확보되지 않아요.',
    );
    expect(wrapper.get('[data-testid="sheet-cta"]').text()).toBe('배송지 입력하기');

    await wrapper.setProps({ open: false });
    await nextTick();

    expect(document.body.style.overflow).toBe('');
    expect(document.activeElement).toBe(openBtn);
    wrapper.unmount();
  });

  it('closes on backdrop click, escape key, and close button unless loading', async () => {
    const wrapper = mount(UiBottomSheet, {
      attachTo: document.body,
      props: {
        open: true,
        title: '배송지 선택',
        teleport: false,
      },
    });
    await nextTick();

    await wrapper.get('[data-testid="wm-sheet-backdrop"]').trigger('click');
    expect(wrapper.emitted('close')?.[0]).toEqual(['backdrop']);

    await wrapper.get('[role="dialog"]').trigger('keydown', { key: 'Escape' });
    expect(wrapper.emitted('close')?.[1]).toEqual(['escape']);

    await wrapper.get('.wm-sheet__close').trigger('click');
    expect(wrapper.emitted('close')?.[2]).toEqual(['close-button']);

    await wrapper.setProps({ loading: true });
    await wrapper.get('[data-testid="wm-sheet-backdrop"]').trigger('click');
    await wrapper.get('[role="dialog"]').trigger('keydown', { key: 'Escape' });
    await wrapper.get('.wm-sheet__close').trigger('click');

    expect(wrapper.emitted('close')).toHaveLength(3);
    wrapper.unmount();
  });

  it('traps focus with Tab inside the bottom sheet', async () => {
    const wrapper = mount(UiBottomSheet, {
      attachTo: document.body,
      props: {
        open: true,
        title: '수량 선택',
        teleport: false,
      },
      slots: {
        footer: '<button type="button" data-testid="confirm-sheet">배송지 입력하기</button>',
      },
    });
    await nextTick();

    const dialog = wrapper.get('[role="dialog"]');
    const closeBtn = wrapper.get('.wm-sheet__close').element as HTMLElement;
    const confirmBtn = wrapper.get('[data-testid="confirm-sheet"]').element as HTMLElement;

    expect(document.activeElement).toBe(closeBtn);
    await dialog.trigger('keydown', { key: 'Tab', shiftKey: true });
    expect(document.activeElement).toBe(confirmBtn);
    await dialog.trigger('keydown', { key: 'Tab' });
    expect(document.activeElement).toBe(closeBtn);

    wrapper.unmount();
  });
});
