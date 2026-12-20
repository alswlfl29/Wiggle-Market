import { mount } from '@vue/test-utils';
import { describe, expect, it } from 'vitest';
import UiTextArea from './UiTextArea.vue';

describe('UiTextArea', () => {
  it('binds label, emits v-model/change events, and shows character count', async () => {
    const wrapper = mount(UiTextArea, {
      attachTo: document.body,
      props: {
        label: '문의 내용',
        modelValue: '안녕하세요',
        maxlength: 200,
        showCount: true,
        required: true,
      },
    });

    const label = wrapper.get('label');
    const textarea = wrapper.get('textarea');

    expect(label.attributes('for')).toBe(textarea.attributes('id'));
    expect(textarea.attributes('aria-required')).toBe('true');
    expect(wrapper.get('.wm-textarea__count').text()).toBe('5/200');

    textarea.element.focus();
    expect(document.activeElement).toBe(textarea.element);

    await textarea.setValue('배송 일정이 궁금합니다.');
    expect(wrapper.emitted('update:modelValue')).toEqual([['배송 일정이 궁금합니다.']]);
    expect(wrapper.emitted('change')).toEqual([['배송 일정이 궁금합니다.']]);
    wrapper.unmount();
  });

  it('connects error message and icon with aria-invalid and role alert', () => {
    const wrapper = mount(UiTextArea, {
      props: {
        label: '신고 사유',
        modelValue: '',
        error: '신고 사유를 입력해 주세요.',
      },
    });

    const textarea = wrapper.get('textarea');
    const message = wrapper.get('.wm-field__message');

    expect(textarea.attributes('aria-invalid')).toBe('true');
    expect(textarea.attributes('aria-describedby')).toBe(message.attributes('id'));
    expect(textarea.attributes('data-state')).toBe('error');
    expect(message.attributes('role')).toBe('alert');
    expect(wrapper.find('.wm-field__status-icon--error').exists()).toBe(true);
    wrapper.unmount();
  });

  it('respects disabled and readonly states without emitting updates', async () => {
    const disabledWrapper = mount(UiTextArea, {
      props: {
        label: '비활성 메모',
        modelValue: '변경 불가',
        disabled: true,
      },
    });

    const disabledEl = disabledWrapper.get('textarea');
    expect(disabledEl.attributes('disabled')).toBeDefined();
    expect(disabledEl.attributes('data-state')).toBe('disabled');
    await disabledEl.trigger('input');
    expect(disabledWrapper.emitted('update:modelValue')).toBeUndefined();
    disabledWrapper.unmount();

    const readonlyWrapper = mount(UiTextArea, {
      props: {
        label: '읽기 전용 메모',
        modelValue: '조회만 가능',
        readonly: true,
      },
    });

    const readonlyEl = readonlyWrapper.get('textarea');
    expect(readonlyEl.attributes('readonly')).toBeDefined();
    expect(readonlyEl.attributes('aria-readonly')).toBe('true');
    expect(readonlyEl.attributes('data-state')).toBe('readonly');
    await readonlyEl.trigger('input');
    expect(readonlyWrapper.emitted('update:modelValue')).toBeUndefined();
    readonlyWrapper.unmount();
  });
});
