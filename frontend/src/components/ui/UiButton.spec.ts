import { mount } from '@vue/test-utils';
import { describe, expect, it } from 'vitest';
import UiButton from './UiButton.vue';

describe('UiButton', () => {
  it('renders default solid brand medium button and emits click', async () => {
    const wrapper = mount(UiButton, {
      slots: { default: '상품 등록' },
    });

    const button = wrapper.get('button');
    expect(button.text()).toBe('상품 등록');
    expect(button.attributes('type')).toBe('button');
    expect(button.classes()).toContain('wm-button--solid');
    expect(button.classes()).toContain('wm-button--brand');
    expect(button.classes()).toContain('wm-button--medium');
    expect(button.attributes('data-state')).toBe('default');

    await button.trigger('click');
    expect(wrapper.emitted('click')).toHaveLength(1);
    wrapper.unmount();
  });

  it('supports keyboard focus and variant/tone/size/fullWidth props', () => {
    const wrapper = mount(UiButton, {
      attachTo: document.body,
      props: {
        variant: 'outlined',
        tone: 'action',
        size: 'small',
        type: 'submit',
        fullWidth: true,
        ariaDescribedby: 'payment-hint',
      },
      slots: { default: '결제하기' },
    });

    const button = wrapper.get('button');
    button.element.focus();

    expect(document.activeElement).toBe(button.element);
    expect(button.attributes('type')).toBe('submit');
    expect(button.attributes('aria-describedby')).toBe('payment-hint');
    expect(button.classes()).toContain('wm-button--outlined');
    expect(button.classes()).toContain('wm-button--action');
    expect(button.classes()).toContain('wm-button--small');
    expect(button.classes()).toContain('wm-button--full');
    wrapper.unmount();
  });

  it('blocks clicks and marks aria-disabled when disabled', async () => {
    const wrapper = mount(UiButton, {
      props: { disabled: true },
      slots: { default: '구매하기' },
    });

    const button = wrapper.get('button');
    expect(button.attributes('disabled')).toBeDefined();
    expect(button.attributes('aria-disabled')).toBe('true');
    expect(button.attributes('data-state')).toBe('disabled');

    await button.trigger('click');
    expect(wrapper.emitted('click')).toBeUndefined();
    wrapper.unmount();
  });

  it('shows loading label, sets aria-busy, keeps slot content, and prevents duplicate clicks', async () => {
    const wrapper = mount(UiButton, {
      props: { loading: true },
      slots: { default: '결제 진행' },
    });

    const button = wrapper.get('button');
    expect(button.attributes('disabled')).toBeDefined();
    expect(button.attributes('aria-busy')).toBe('true');
    expect(button.attributes('aria-disabled')).toBe('true');
    expect(button.attributes('data-state')).toBe('loading');
    expect(wrapper.get('.wm-button__loading').text()).toContain('확인 중');
    expect(wrapper.get('.wm-button__content').text()).toBe('결제 진행');
    expect(wrapper.get('.wm-button__content').classes()).toContain('wm-button__content--hidden');

    await button.trigger('click');
    await button.trigger('click');
    expect(wrapper.emitted('click')).toBeUndefined();
    wrapper.unmount();
  });

  it('supports custom loadingLabel', () => {
    const wrapper = mount(UiButton, {
      props: { loading: true, loadingLabel: '저장 중' },
      slots: { default: '저장' },
    });

    expect(wrapper.get('.wm-button__loading').text()).toContain('저장 중');
    wrapper.unmount();
  });
});
