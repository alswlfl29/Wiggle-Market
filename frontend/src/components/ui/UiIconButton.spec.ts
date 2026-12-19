import { mount } from '@vue/test-utils';
import { describe, expect, it } from 'vitest';
import UiIconButton from './UiIconButton.vue';

describe('UiIconButton', () => {
  it('requires an accessible name, hides decorative icon slot, and emits click', async () => {
    const wrapper = mount(UiIconButton, {
      props: { ariaLabel: '닫기' },
      slots: { default: '<svg viewBox="0 0 24 24"><path d="M6 6l12 12" /></svg>' },
    });

    const button = wrapper.get('button');
    expect(button.attributes('type')).toBe('button');
    expect(button.attributes('aria-label')).toBe('닫기');
    expect(button.attributes('data-state')).toBe('default');
    expect(button.classes()).toContain('wm-icon-button--ghost');
    expect(button.classes()).toContain('wm-icon-button--neutral');
    expect(button.classes()).toContain('wm-icon-button--medium');
    expect(wrapper.get('.wm-icon-button__icon').attributes('aria-hidden')).toBe('true');

    await button.trigger('click');
    expect(wrapper.emitted('click')).toHaveLength(1);
    wrapper.unmount();
  });

  it('supports keyboard focus, pressed toggle state, and size/variant/tone props', () => {
    const wrapper = mount(UiIconButton, {
      attachTo: document.body,
      props: {
        ariaLabel: '찜하기',
        variant: 'solid',
        tone: 'brand',
        size: 'large',
        pressed: true,
      },
      slots: { default: '♥' },
    });

    const button = wrapper.get('button');
    button.element.focus();

    expect(document.activeElement).toBe(button.element);
    expect(button.attributes('aria-pressed')).toBe('true');
    expect(button.classes()).toContain('wm-icon-button--solid');
    expect(button.classes()).toContain('wm-icon-button--brand');
    expect(button.classes()).toContain('wm-icon-button--large');
    wrapper.unmount();
  });

  it('blocks click events when disabled', async () => {
    const wrapper = mount(UiIconButton, {
      props: { ariaLabel: '삭제', disabled: true },
      slots: { default: '×' },
    });

    const button = wrapper.get('button');
    expect(button.attributes('disabled')).toBeDefined();
    expect(button.attributes('aria-disabled')).toBe('true');
    expect(button.attributes('data-state')).toBe('disabled');

    await button.trigger('click');
    expect(wrapper.emitted('click')).toBeUndefined();
    wrapper.unmount();
  });

  it('sets aria-busy, updates aria-label, and prevents duplicate clicks when loading', async () => {
    const wrapper = mount(UiIconButton, {
      props: { ariaLabel: '새로고침', loading: true },
      slots: { default: '↻' },
    });

    const button = wrapper.get('button');
    expect(button.attributes('disabled')).toBeDefined();
    expect(button.attributes('aria-busy')).toBe('true');
    expect(button.attributes('aria-disabled')).toBe('true');
    expect(button.attributes('aria-label')).toBe('새로고침 (확인 중)');
    expect(button.attributes('data-state')).toBe('loading');
    expect(wrapper.find('.wm-icon-button__spinner').exists()).toBe(true);
    expect(wrapper.find('.wm-icon-button__icon').exists()).toBe(false);

    await button.trigger('click');
    await button.trigger('click');
    expect(wrapper.emitted('click')).toBeUndefined();
    wrapper.unmount();
  });
});
