import { mount } from '@vue/test-utils';
import { describe, expect, it } from 'vitest';
import UiChip from './UiChip.vue';

describe('UiChip', () => {
  it('toggles selected state and exposes visual and accessibility indicators', async () => {
    const wrapper = mount(UiChip, {
      props: {
        label: '유모차',
        value: 'stroller',
        selected: false,
      },
    });

    const button = wrapper.get('button');
    expect(button.attributes('aria-pressed')).toBe('false');
    expect(button.attributes('data-selected')).toBe('false');
    expect(button.attributes('data-state')).toBe('default');
    expect(wrapper.find('.wm-chip__check').exists()).toBe(false);

    await button.trigger('click');
    expect(wrapper.emitted('update:selected')).toEqual([[true]]);
    expect(wrapper.emitted('select')).toEqual([[{ selected: true, value: 'stroller' }]]);

    await wrapper.setProps({ selected: true });
    expect(button.attributes('aria-pressed')).toBe('true');
    expect(button.attributes('data-selected')).toBe('true');
    expect(button.attributes('data-state')).toBe('selected');
    expect(wrapper.find('.wm-chip__check').exists()).toBe(true);
    wrapper.unmount();
  });

  it('blocks click events when disabled', async () => {
    const wrapper = mount(UiChip, {
      props: {
        label: '품절 제외',
        value: 'in-stock',
        disabled: true,
      },
    });

    const button = wrapper.get('button');
    expect(button.attributes('disabled')).toBeDefined();
    expect(button.attributes('aria-disabled')).toBe('true');
    expect(button.attributes('data-state')).toBe('disabled');

    await button.trigger('click');
    expect(wrapper.emitted('update:selected')).toBeUndefined();
    expect(wrapper.emitted('select')).toBeUndefined();
    expect(wrapper.emitted('click')).toBeUndefined();
    wrapper.unmount();
  });

  it('supports removable chip with separate remove button and Delete/Backspace keys', async () => {
    const wrapper = mount(UiChip, {
      props: {
        label: '강남구',
        value: 'gangnam',
        selected: true,
        removable: true,
      },
    });

    const trigger = wrapper.get('.wm-chip__trigger');
    const removeButton = wrapper.get('.wm-chip__remove');

    expect(trigger.attributes('aria-pressed')).toBe('true');
    expect(removeButton.attributes('aria-label')).toBe('강남구 필터 제거');

    await removeButton.trigger('click');
    expect(wrapper.emitted('remove')).toEqual([['gangnam']]);
    expect(wrapper.emitted('update:selected')).toBeUndefined();

    await trigger.trigger('keydown', { key: 'Backspace' });
    await trigger.trigger('keydown', { key: 'Delete' });
    expect(wrapper.emitted('remove')).toEqual([['gangnam'], ['gangnam'], ['gangnam']]);
    wrapper.unmount();
  });

  it('blocks remove button and keyboard remove when removable chip is disabled', async () => {
    const wrapper = mount(UiChip, {
      props: {
        label: '카시트',
        value: 'carseat',
        removable: true,
        disabled: true,
      },
    });

    const trigger = wrapper.get('.wm-chip__trigger');
    const removeButton = wrapper.get('.wm-chip__remove');
    expect(trigger.attributes('disabled')).toBeDefined();
    expect(removeButton.attributes('disabled')).toBeDefined();

    await removeButton.trigger('click');
    await trigger.trigger('keydown', { key: 'Delete' });
    expect(wrapper.emitted('remove')).toBeUndefined();
    wrapper.unmount();
  });
});
