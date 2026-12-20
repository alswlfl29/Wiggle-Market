import { mount } from '@vue/test-utils';
import { describe, expect, it } from 'vitest';
import UiRadio from './UiRadio.vue';

describe('UiRadio', () => {
  it('selects radio value, connects label, and emits update:modelValue and change', async () => {
    const wrapper = mount(UiRadio, {
      attachTo: document.body,
      props: {
        name: 'tradeType',
        label: '나눔',
        value: 'SHARE',
        modelValue: 'USED',
        required: true,
      },
    });

    const label = wrapper.get('label');
    const input = wrapper.get<HTMLInputElement>('input[type="radio"]');

    expect(label.attributes('for')).toBe(input.attributes('id'));
    expect(input.attributes('name')).toBe('tradeType');
    expect(input.attributes('aria-required')).toBe('true');
    expect(input.attributes('data-state')).toBe('unchecked');

    input.element.focus();
    expect(document.activeElement).toBe(input.element);

    await input.setValue();
    expect(wrapper.emitted('update:modelValue')).toEqual([['SHARE']]);
    expect(wrapper.emitted('change')).toEqual([['SHARE']]);
    wrapper.unmount();
  });

  it('connects error message via aria-describedby and aria-invalid', () => {
    const wrapper = mount(UiRadio, {
      props: {
        name: 'role',
        label: '판매 업체',
        value: 'SELLER',
        modelValue: null,
        error: '가입 유형을 선택해 주세요.',
      },
    });

    const input = wrapper.get<HTMLInputElement>('input[type="radio"]');
    const message = wrapper.get('.wm-choice__message');

    expect(input.attributes('aria-invalid')).toBe('true');
    expect(input.attributes('aria-describedby')).toBe(message.attributes('id'));
    expect(message.attributes('role')).toBe('alert');
    wrapper.unmount();
  });

  it('blocks selection when disabled or readonly', async () => {
    const disabledWrapper = mount(UiRadio, {
      props: {
        name: 'delivery',
        label: '방문 수령',
        value: 'PICKUP',
        modelValue: 'PARCEL',
        disabled: true,
      },
    });

    const disabledInput = disabledWrapper.get('input');
    expect(disabledInput.attributes('disabled')).toBeDefined();
    expect(disabledInput.attributes('data-state')).toBe('disabled');
    await disabledInput.trigger('change');
    expect(disabledWrapper.emitted('update:modelValue')).toBeUndefined();
    disabledWrapper.unmount();

    const readonlyWrapper = mount(UiRadio, {
      props: {
        name: 'delivery',
        label: '택배 배송',
        value: 'PARCEL',
        modelValue: 'PARCEL',
        readonly: true,
      },
    });

    const readonlyInput = readonlyWrapper.get('input');
    expect(readonlyInput.attributes('aria-readonly')).toBe('true');
    expect(readonlyInput.attributes('data-state')).toBe('readonly');
    await readonlyInput.trigger('change');
    expect(readonlyWrapper.emitted('update:modelValue')).toBeUndefined();
    readonlyWrapper.unmount();
  });
});
