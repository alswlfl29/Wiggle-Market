import { defineComponent, ref } from 'vue';
import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { useUnsavedChangesGuard } from './useUnsavedChangesGuard';

function createGuardTestApp(options?: {
  confirm?: (message: string) => boolean;
  shouldBypass?: (to: { path: string }) => boolean;
}) {
  const dirty = ref(false);
  let allowNext: (() => void) | null = null;

  const FormView = defineComponent({
    setup() {
      const guard = useUnsavedChangesGuard(dirty, {
        confirm: options?.confirm,
        shouldBypass: options?.shouldBypass,
      });
      allowNext = guard.allowNextNavigation;
      return {};
    },
    template: '<div>form</div>',
  });

  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/form', component: FormView },
      { path: '/other', component: { template: '<div>other</div>' } },
      { path: '/login', component: { template: '<div>login</div>' } },
    ],
  });

  return {
    router,
    dirty,
    allowNextNavigation: () => allowNext?.(),
  };
}

describe('useUnsavedChangesGuard', () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('prevents beforeunload only when isDirty is true', async () => {
    const { router, dirty } = createGuardTestApp();
    await router.push('/form');
    await router.isReady();

    const wrapper = mount({ template: '<router-view />' }, { global: { plugins: [router] } });

    const cleanEvent = new Event('beforeunload', { cancelable: true });
    window.dispatchEvent(cleanEvent);
    expect(cleanEvent.defaultPrevented).toBe(false);

    dirty.value = true;
    const dirtyEvent = new Event('beforeunload', { cancelable: true });
    window.dispatchEvent(dirtyEvent);
    expect(dirtyEvent.defaultPrevented).toBe(true);

    wrapper.unmount();
  });

  it('prompts on SPA route leave when dirty and stays on cancel', async () => {
    const confirmMock = vi.fn().mockReturnValue(false);
    const { router, dirty } = createGuardTestApp({ confirm: confirmMock });
    await router.push('/form');
    await router.isReady();

    const wrapper = mount({ template: '<router-view />' }, { global: { plugins: [router] } });
    dirty.value = true;

    await router.push('/other');
    await flushPromises();

    expect(confirmMock).toHaveBeenCalledTimes(1);
    expect(router.currentRoute.value.path).toBe('/form');

    confirmMock.mockReturnValue(true);
    await router.push('/other');
    await flushPromises();
    expect(router.currentRoute.value.path).toBe('/other');

    wrapper.unmount();
  });

  it('bypasses confirmation when allowNextNavigation is called or shouldBypass matches', async () => {
    const confirmMock = vi.fn().mockReturnValue(false);
    const { router, dirty, allowNextNavigation } = createGuardTestApp({
      confirm: confirmMock,
      shouldBypass: (to) => to.path === '/login',
    });
    await router.push('/form');
    await router.isReady();

    const wrapper = mount({ template: '<router-view />' }, { global: { plugins: [router] } });
    dirty.value = true;

    await router.push('/login');
    await flushPromises();
    expect(confirmMock).not.toHaveBeenCalled();
    expect(router.currentRoute.value.path).toBe('/login');

    await router.push('/form');
    await flushPromises();
    dirty.value = true;
    allowNextNavigation();

    await router.push('/other');
    await flushPromises();
    expect(confirmMock).not.toHaveBeenCalled();
    expect(router.currentRoute.value.path).toBe('/other');

    wrapper.unmount();
  });
});
