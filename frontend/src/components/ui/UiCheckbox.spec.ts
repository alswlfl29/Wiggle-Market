import { mount } from '@vue/test-utils';
import { describe, expect, it } from 'vitest';
import UiCheckbox from './UiCheckbox.vue';

describe('UiCheckbox', () => {
  it('toggles checked state, connects label, and emits update:modelValue and change', async () => {
    const wrapper = mount(UiCheckbox, {
      attachTo: document.body,
      props: {
        label: '주문 내용 및 결제 조건에 동의합니다.',
        modelValue: false,
        required: true,
      },
    });

    const label = wrapper.get('label');
    const input = wrapper.get<HTMLInputElement>('input[type="checkbox"]');

    expect(label.attributes('for')).toBe(input.attributes('id'));
    expect(input.attributes('aria-required')).toBe('true');
    expect(input.attributes('data-state')).toBe('unchecked');

    input.element.focus();
    expect(document.activeElement).toBe(input.element);

    await input.setValue(true);
    expect(wrapper.emitted('update:modelValue')).toEqual([[true]]);
    expect(wrapper.emitted('change')).toEqual([[true]]);
    wrapper.unmount();
  });

  it('supports indeterminate state and error accessibility attributes', () => {
    const wrapper = mount(UiCheckbox, {
      props: {
        label: '전체 동의',
        modelValue: false,
        indeterminate: true,
        error: '필수 약관에 동의해 주세요.',
      },
    });

    const input = wrapper.get<HTMLInputElement>('input[type="checkbox"]');
    const message = wrapper.get('.wm-choice__message');

    expect((input.element as HTMLInputElement).indeterminate).toBe(true);
    expect(input.attributes('aria-invalid')).toBe('true');
    expect(input.attributes('aria-describedby')).toBe(message.attributes('id'));
    expect(message.attributes('role')).toBe('alert');
    expect(wrapper.get('.wm-checkbox__mark').text()).toBe('−');
    wrapper.unmount();
  });

  it('blocks changes when disabled or readonly', async () => {
    const disabledWrapper = mount(UiCheckbox, {
      props: {
        label: '비활성 항목',
        modelValue: false,
        disabled: true,
      },
    });

    const disabledInput = disabledWrapper.get('input');
    expect(disabledInput.attributes('disabled')).toBeDefined();
    expect(disabledInput.attributes('data-state')).toBe('disabled');
    await disabledInput.trigger('change');
    expect(disabledWrapper.emitted('update:modelValue')).toBeUndefined();
    disabledWrapper.unmount();

    const readonlyWrapper = mount(UiCheckbox, {
      props: {
        label: '읽기 전용 항목',
        modelValue: true,
        readonly: true,
      },
    });

    const readonlyInput = readonlyWrapper.get('input');
    expect(readonlyInput.attributes('aria-readonly')).toBe('true');
    expect(readonlyInput.attributes('data-state')).toBe('readonly');
    (readonlyInput.element as HTMLInputElement).checked = false;
    await readonlyInput.trigger('change');
    expect(readonlyWrapper.emitted('update:modelValue')).toBeUndefined();
    expect((readonlyInput.element as HTMLInputElement).checked).toBe(true);
    readonlyWrapper.unmount();
  });
});
