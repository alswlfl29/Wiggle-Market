import { mount } from '@vue/test-utils';
import { describe, expect, it } from 'vitest';
import UiBadge from './UiBadge.vue';

describe('UiBadge', () => {
  it('renders label, tone, variant, size, and optional status dot', () => {
    const wrapper = mount(UiBadge, {
      props: {
        label: '판매중',
        tone: 'positive',
        variant: 'soft',
        size: 'small',
        dot: true,
        role: 'status',
      },
    });

    expect(wrapper.text()).toBe('판매중');
    expect(wrapper.attributes('role')).toBe('status');
    expect(wrapper.attributes('data-tone')).toBe('positive');
    expect(wrapper.attributes('data-variant')).toBe('soft');
    expect(wrapper.attributes('data-size')).toBe('small');
    expect(wrapper.classes()).toContain('wm-badge--positive');
    expect(wrapper.classes()).toContain('wm-badge--soft');
    expect(wrapper.classes()).toContain('wm-badge--small');
    expect(wrapper.find('.wm-badge__dot').exists()).toBe(true);
    wrapper.unmount();
  });

  it('renders default slot and icon slot with accessible label', () => {
    const wrapper = mount(UiBadge, {
      props: {
        tone: 'error',
        variant: 'outlined',
        ariaLabel: '리콜 주의 상품',
      },
      slots: {
        icon: '!',
        default: '리콜 주의',
      },
    });

    expect(wrapper.attributes('aria-label')).toBe('리콜 주의 상품');
    expect(wrapper.find('.wm-badge__icon').text()).toBe('!');
    expect(wrapper.find('.wm-badge__label').text()).toBe('리콜 주의');
    expect(wrapper.classes()).toContain('wm-badge--error');
    expect(wrapper.classes()).toContain('wm-badge--outlined');
    wrapper.unmount();
  });
});
