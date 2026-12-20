import { mount } from '@vue/test-utils';
import { describe, expect, it } from 'vitest';
import UiTextField from './UiTextField.vue';

describe('UiTextField', () => {
  it('binds label, v-model input/change events, and focus/blur events', async () => {
    const wrapper = mount(UiTextField, {
      attachTo: document.body,
      props: {
        label: '닉네임',
        modelValue: '',
        placeholder: '닉네임을 입력하세요',
        hint: '2~12자 이내로 입력해 주세요.',
        required: true,
      },
    });

    const label = wrapper.get('label');
    const input = wrapper.get('input');
    const message = wrapper.get('.wm-field__message');

    expect(label.attributes('for')).toBe(input.attributes('id'));
    expect(input.attributes('required')).toBeDefined();
    expect(input.attributes('aria-required')).toBe('true');
    expect(input.attributes('aria-describedby')).toBe(message.attributes('id'));
    expect(message.text()).toBe('2~12자 이내로 입력해 주세요.');

    input.element.focus();
    expect(document.activeElement).toBe(input.element);
    expect(wrapper.emitted('focus')).toHaveLength(1);

    await input.setValue('꼬물이');
    expect(wrapper.emitted('update:modelValue')).toEqual([['꼬물이']]);
    expect(wrapper.emitted('change')).toEqual([['꼬물이']]);

    await input.trigger('blur');
    expect(wrapper.emitted('blur')).toHaveLength(1);
    wrapper.unmount();
  });

  it('connects error message via aria-describedby, aria-invalid, and alert role', () => {
    const wrapper = mount(UiTextField, {
      props: {
        label: '이메일',
        modelValue: 'invalid',
        error: '올바른 이메일 형식이 아닙니다.',
        ariaDescribedby: 'external-note',
      },
    });

    const input = wrapper.get('input');
    const message = wrapper.get('.wm-field__message');

    expect(input.attributes('aria-invalid')).toBe('true');
    expect(input.attributes('data-state')).toBe('error');
    expect(input.attributes('aria-describedby')).toBe(`external-note ${message.attributes('id')}`);
    expect(message.attributes('role')).toBe('alert');
    expect(wrapper.find('.wm-field__status-icon--error').exists()).toBe(true);
    wrapper.unmount();
  });

  it('supports success state and clearable button with focus restoration', async () => {
    const wrapper = mount(UiTextField, {
      attachTo: document.body,
      props: {
        label: '인증번호',
        modelValue: '123456',
        successMessage: '확인이 완료되었습니다.',
        clearable: true,
      },
    });

    const input = wrapper.get('input');
    expect(input.attributes('data-state')).toBe('success');
    expect(wrapper.find('.wm-field__status-icon--success').exists()).toBe(true);

    const clearButton = wrapper.get('.wm-textfield__clear');
    await clearButton.trigger('click');

    expect(wrapper.emitted('update:modelValue')).toEqual([['']]);
    expect(wrapper.emitted('clear')).toHaveLength(1);
    expect(document.activeElement).toBe(input.element);
    wrapper.unmount();
  });

  it('blocks input events when disabled or readonly and sets accessibility attributes', async () => {
    const disabledWrapper = mount(UiTextField, {
      props: {
        label: '이메일',
        modelValue: 'user@example.com',
        disabled: true,
        clearable: true,
      },
    });

    const disabledInput = disabledWrapper.get('input');
    expect(disabledInput.attributes('disabled')).toBeDefined();
    expect(disabledInput.attributes('data-state')).toBe('disabled');
    expect(disabledWrapper.find('.wm-textfield__clear').exists()).toBe(false);

    await disabledInput.trigger('input');
    expect(disabledWrapper.emitted('update:modelValue')).toBeUndefined();
    disabledWrapper.unmount();

    const readonlyWrapper = mount(UiTextField, {
      attachTo: document.body,
      props: {
        label: '우편번호',
        modelValue: '06236',
        readonly: true,
        clearable: true,
      },
    });

    const readonlyInput = readonlyWrapper.get('input');
    readonlyInput.element.focus();
    expect(document.activeElement).toBe(readonlyInput.element);
    expect(readonlyInput.attributes('readonly')).toBeDefined();
    expect(readonlyInput.attributes('aria-readonly')).toBe('true');
    expect(readonlyInput.attributes('data-state')).toBe('readonly');
    expect(readonlyWrapper.find('.wm-textfield__clear').exists()).toBe(false);

    await readonlyInput.trigger('input');
    expect(readonlyWrapper.emitted('update:modelValue')).toBeUndefined();
    readonlyWrapper.unmount();
  });
});
