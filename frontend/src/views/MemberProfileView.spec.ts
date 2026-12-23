import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearAuthSession } from '../features/auth/composables/useAuthSession';
import { ApiError } from '../types/apiError';
import MemberProfileView from './MemberProfileView.vue';

const api = vi.hoisted(() => ({ fetchMyProfile: vi.fn(), updateMyProfile: vi.fn() }));
vi.mock('../features/auth/api/authApi', () => api);
const profile = {
  id: '1',
  role: 'MEMBER',
  nickname: '현재회원',
  region: '역삼동',
  profile_image_url: null,
};
const wrappers: ReturnType<typeof mount>[] = [];
async function setup() {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/my/profile', component: MemberProfileView },
      { path: '/:pathMatch(.*)*', component: { template: '<div />' } },
    ],
  });
  await router.push('/my/profile');
  const wrapper = mount(MemberProfileView, {
    global: {
      plugins: [router],
      stubs: {
        RegionSearchSheet: {
          name: 'RegionSearchSheet',
          props: ['open'],
          emits: ['select', 'update:open'],
          template: '<div />',
        },
      },
    },
  });
  wrappers.push(wrapper);
  await flushPromises();
  return wrapper;
}
beforeEach(() => {
  vi.resetAllMocks();
  clearAuthSession({ broadcast: false });
  api.fetchMyProfile.mockResolvedValue(profile);
});
afterEach(() => {
  wrappers.splice(0).forEach((wrapper) => wrapper.unmount());
  document.body.innerHTML = '';
});

describe('member profile editing', () => {
  it('hides naver avatar helper copy, toggles save button state on edit, and shows modal on save', async () => {
    api.updateMyProfile.mockResolvedValue({ ...profile, region: '서교동' });
    const wrapper = await setup();
    expect(wrapper.text()).not.toContain('프로필 사진은 네이버 계정의 사진을 사용해요');
    const submitButton = wrapper.get('button[type="submit"]');
    expect(submitButton.attributes('disabled')).toBeDefined();
    expect(submitButton.attributes('data-state')).toBe('disabled');

    await wrapper.get('input').setValue('새닉네임');
    expect(submitButton.attributes('disabled')).toBeUndefined();
    expect(submitButton.attributes('data-state')).toBe('default');

    await wrapper.get('input').setValue('현재회원');
    expect(submitButton.attributes('disabled')).toBeDefined();

    wrapper.findComponent({ name: 'RegionSearchSheet' }).vm.$emit('select', {
      regionCode: '1144012000',
      regionLevel: 'DONG',
      displayName: '서울 마포구 서교동',
    });
    await flushPromises();
    expect(submitButton.attributes('disabled')).toBeUndefined();

    await wrapper.get('form').trigger('submit');
    await flushPromises();
    expect(api.updateMyProfile.mock.calls[0]?.[0]).toEqual({
      region_code: '1144012000',
      region_level: 'DONG',
    });
    expect(wrapper.get('input').element.value).toBe('현재회원');
    expect(wrapper.get('[data-testid="profile-region"]').text()).toBe('서교동');
    expect(submitButton.attributes('disabled')).toBeDefined();

    const dialog = document.body.querySelector('[role="dialog"]');
    expect(dialog).not.toBeNull();
    expect(dialog?.textContent).toContain('프로필을 저장했어요');

    const confirmButton = Array.from(dialog?.querySelectorAll('button') ?? []).find((button) =>
      button.textContent?.includes('확인'),
    );
    confirmButton?.click();
    await flushPromises();
    expect(document.body.querySelector('[role="dialog"]')).toBeNull();
  });
  it.each(['12', 'a', '공 백', '010-1234-5678', 'a'.repeat(21)])(
    'rejects invalid nickname %s without request',
    async (nickname) => {
      const wrapper = await setup();
      await wrapper.get('input').setValue(nickname);
      await wrapper.get('form').trigger('submit');
      expect(api.updateMyProfile).not.toHaveBeenCalled();
      expect(wrapper.text()).toContain('2~20자');
    },
  );
  it('retains nickname and region on duplicate and network failures, then retries', async () => {
    api.updateMyProfile.mockRejectedValueOnce(
      new ApiError({ kind: 'api', status: 409, code: 'DUPLICATE_NICKNAME', message: 'duplicate' }),
    );
    api.updateMyProfile.mockRejectedValueOnce(new Error('offline'));
    const wrapper = await setup();
    await wrapper.get('input').setValue('새닉네임');
    await wrapper.get('form').trigger('submit');
    await flushPromises();
    expect(wrapper.text()).toContain('이미 사용 중');
    expect(wrapper.get('input').element.value).toBe('새닉네임');
    await wrapper.get('form').trigger('submit');
    await flushPromises();
    expect(wrapper.text()).toContain('입력은 유지');
    expect(api.updateMyProfile.mock.calls[1]?.[0]).toEqual({ nickname: '새닉네임' });
  });
  it('aborts pending save and ignores late response after logout', async () => {
    let resolve!: (value: unknown) => void;
    api.updateMyProfile.mockReturnValue(
      new Promise((done) => {
        resolve = done;
      }),
    );
    const wrapper = await setup();
    await wrapper.get('input').setValue('새닉네임');
    await wrapper.get('form').trigger('submit');
    clearAuthSession({ broadcast: false });
    resolve({ ...profile, nickname: '새닉네임' });
    await flushPromises();
    expect(api.updateMyProfile.mock.calls[0]?.[1].aborted).toBe(true);
    expect(wrapper.find('input').exists()).toBe(false);
    expect(wrapper.text()).toContain('로그인이 필요');
  });
  it('blocks other roles and falls back on invalid avatar URLs', async () => {
    api.fetchMyProfile.mockResolvedValueOnce({ ...profile, role: 'SELLER' });
    const denied = await setup();
    expect(denied.find('form').exists()).toBe(false);
    expect(denied.text()).toContain('일반 회원만');
    api.fetchMyProfile.mockResolvedValueOnce({
      ...profile,
      profile_image_url: 'javascript:alert(1)',
    });
    const wrapper = await setup();
    expect(wrapper.find('img').exists()).toBe(false);
    expect(wrapper.find('[aria-label="기본 프로필 사진"]').exists()).toBe(true);
  });
});
