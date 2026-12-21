import { mount } from '@vue/test-utils';
import { nextTick } from 'vue';
import { afterEach, describe, expect, it } from 'vitest';
import UiModal from './UiModal.vue';

describe('UiModal', () => {
  afterEach(() => {
    document.body.innerHTML = '';
    document.body.style.overflow = '';
  });

  it('locks body scroll, moves focus inside on open, and restores focus on close', async () => {
    const trigger = document.createElement('button');
    trigger.textContent = '열기';
    document.body.appendChild(trigger);
    trigger.focus();
    expect(document.activeElement).toBe(trigger);

    const wrapper = mount(UiModal, {
      attachTo: document.body,
      props: {
        open: false,
        title: '안내 모달',
        description: '본문 설명입니다.',
        teleport: false,
      },
      slots: {
        default: '<button type="button" data-testid="inner-btn">내부 버튼</button>',
      },
    });

    await wrapper.setProps({ open: true });
    await nextTick();

    const dialog = wrapper.get('[role="dialog"]');
    expect(dialog.attributes('aria-modal')).toBe('true');
    expect(document.body.style.overflow).toBe('hidden');
    expect(dialog.element.contains(document.activeElement)).toBe(true);
    expect(wrapper.find('[data-testid="wm-modal-body"]').exists()).toBe(true);

    await wrapper.setProps({ open: false });
    await nextTick();

    expect(document.body.style.overflow).toBe('');
    expect(document.activeElement).toBe(trigger);
    wrapper.unmount();
  });

  it('traps focus with Tab and Shift+Tab inside the modal', async () => {
    const wrapper = mount(UiModal, {
      attachTo: document.body,
      props: {
        open: true,
        title: '포커스 트랩',
        teleport: false,
      },
      slots: {
        footer: '<button type="button" data-testid="last-btn">확인</button>',
      },
    });
    await nextTick();

    const dialog = wrapper.get('[role="dialog"]');
    const closeBtn = wrapper.get('.wm-modal__close').element as HTMLElement;
    const lastBtn = wrapper.get('[data-testid="last-btn"]').element as HTMLElement;

    expect(document.activeElement).toBe(closeBtn);

    await dialog.trigger('keydown', { key: 'Tab', shiftKey: true });
    expect(document.activeElement).toBe(lastBtn);

    await dialog.trigger('keydown', { key: 'Tab' });
    expect(document.activeElement).toBe(closeBtn);

    wrapper.unmount();
  });

  it('closes via backdrop, escape key, and close button', async () => {
    const wrapper = mount(UiModal, {
      attachTo: document.body,
      props: {
        open: true,
        title: '닫기 테스트',
        teleport: false,
      },
    });
    await nextTick();

    await wrapper.get('[data-testid="wm-modal-backdrop"]').trigger('click');
    expect(wrapper.emitted('close')?.[0]).toEqual(['backdrop']);
    expect(wrapper.emitted('update:open')?.[0]).toEqual([false]);

    await wrapper.get('[role="dialog"]').trigger('keydown', { key: 'Escape' });
    expect(wrapper.emitted('close')?.[1]).toEqual(['escape']);

    await wrapper.get('.wm-modal__close').trigger('click');
    expect(wrapper.emitted('close')?.[2]).toEqual(['close-button']);

    wrapper.unmount();
  });

  it('blocks closing via backdrop, escape, and close button while loading', async () => {
    const wrapper = mount(UiModal, {
      attachTo: document.body,
      props: {
        open: true,
        title: '처리 중 모달',
        loading: true,
        teleport: false,
      },
    });
    await nextTick();

    expect(wrapper.get('[role="dialog"]').attributes('aria-busy')).toBe('true');

    await wrapper.get('[data-testid="wm-modal-backdrop"]').trigger('click');
    await wrapper.get('[role="dialog"]').trigger('keydown', { key: 'Escape' });
    await wrapper.get('.wm-modal__close').trigger('click');

    expect(wrapper.emitted('close')).toBeUndefined();
    expect(wrapper.emitted('update:open')).toBeUndefined();

    wrapper.unmount();
  });

  it('closes only the topmost overlay on Escape even when focus is on document body and keeps scroll locked until all overlays close', async () => {
    const bottomModal = mount(UiModal, {
      attachTo: document.body,
      props: {
        open: true,
        title: '하단 모달',
        teleport: false,
      },
    });
    await nextTick();

    const topModal = mount(UiModal, {
      attachTo: document.body,
      props: {
        open: true,
        title: '상단 확인 모달',
        teleport: false,
      },
    });
    await nextTick();

    (document.activeElement as HTMLElement | null)?.blur();
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));

    expect(topModal.emitted('close')?.[0]).toEqual(['escape']);
    expect(bottomModal.emitted('close')).toBeUndefined();

    await topModal.setProps({ open: false });
    await nextTick();
    expect(document.body.style.overflow).toBe('hidden');

    await bottomModal.setProps({ open: false });
    await nextTick();
    expect(document.body.style.overflow).toBe('');

    topModal.unmount();
    bottomModal.unmount();
  });
});
