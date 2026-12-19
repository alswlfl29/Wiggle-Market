import { mount } from '@vue/test-utils';
import { describe, expect, it } from 'vitest';
import UiSwitch from './UiSwitch.vue';

describe('UiSwitch', () => {
  it('renders role=switch with aria-checked and toggles on click', async () => {
    const wrapper = mount(UiSwitch, {
      attachTo: document.body,
      props: {
        label: '알림 수신',
        modelValue: false,
        hint: '쪽지 도착 알림을 받습니다.',
      },
    });

    const button = wrapper.get<HTMLButtonElement>('button[role="switch"]');
    const label = wrapper.get('label');
    const message = wrapper.get('.wm-switch__message');

    expect(label.attributes('for')).toBe(button.attributes('id'));
    expect(button.attributes('aria-checked')).toBe('false');
    expect(button.attributes('aria-labelledby')).toBe(label.attributes('id'));
    expect(button.attributes('aria-describedby')).toBe(message.attributes('id'));
    expect(button.attributes('data-state')).toBe('unchecked');

    button.element.focus();
    expect(document.activeElement).toBe(button.element);

    await button.trigger('click');
    expect(wrapper.emitted('update:modelValue')).toEqual([[true]]);
    expect(wrapper.emitted('change')).toEqual([[true]]);
    wrapper.unmount();
  });

  it('connects error message via aria-invalid and alert role', () => {
    const wrapper = mount(UiSwitch, {
      props: {
        label: '필수 설정',
        modelValue: false,
        required: true,
        error: '이 설정을 켜야 계속할 수 있습니다.',
      },
    });

    const button = wrapper.get<HTMLButtonElement>('button[role="switch"]');
    const message = wrapper.get('.wm-switch__message');

    expect(button.attributes('aria-required')).toBe('true');
    expect(button.attributes('aria-invalid')).toBe('true');
    expect(button.attributes('aria-describedby')).toBe(message.attributes('id'));
    expect(message.attributes('role')).toBe('alert');
    wrapper.unmount();
  });

  it('blocks toggle when disabled or readonly while preserving focus on readonly', async () => {
    const disabledWrapper = mount(UiSwitch, {
      props: {
        label: '비활성 스위치',
        modelValue: false,
        disabled: true,
      },
    });

    const disabledButton = disabledWrapper.get('button[role="switch"]');
    expect(disabledButton.attributes('disabled')).toBeDefined();
    expect(disabledButton.attributes('aria-disabled')).toBe('true');
    expect(disabledButton.attributes('data-state')).toBe('disabled');
    await disabledButton.trigger('click');
    expect(disabledWrapper.emitted('update:modelValue')).toBeUndefined();
    disabledWrapper.unmount();

    const readonlyWrapper = mount(UiSwitch, {
      attachTo: document.body,
      props: {
        label: '읽기 전용 스위치',
        modelValue: true,
        readonly: true,
      },
    });

    const readonlyButton = readonlyWrapper.get<HTMLButtonElement>('button[role="switch"]');
    readonlyButton.element.focus();
    expect(document.activeElement).toBe(readonlyButton.element);
    expect(readonlyButton.attributes('aria-checked')).toBe('true');
    expect(readonlyButton.attributes('aria-readonly')).toBe('true');
    expect(readonlyButton.attributes('data-state')).toBe('readonly');

    await readonlyButton.trigger('click');
    expect(readonlyWrapper.emitted('update:modelValue')).toBeUndefined();
    readonlyWrapper.unmount();
  });
});
