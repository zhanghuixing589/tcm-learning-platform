import { flushPromises, mount, type VueWrapper } from '@vue/test-utils';
import { createPinia } from 'pinia';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import ReportDialog from './ReportDialog.vue';
import { governanceApi, type CommunityReport } from './governanceApi';
import { useSessionStore } from '../../shared/stores/session';

let wrapper: VueWrapper | undefined;
beforeEach(() => {
 Object.defineProperty(HTMLDialogElement.prototype, 'showModal', { configurable: true, value: vi.fn(function(this: HTMLDialogElement) { this.open = true; }) });
 Object.defineProperty(HTMLDialogElement.prototype, 'close', { configurable: true, value: vi.fn() });
});
afterEach(() => { wrapper?.unmount(); wrapper = undefined; vi.restoreAllMocks(); document.body.innerHTML = ''; });
function setup() {
 const pinia = createPinia(), session = useSessionStore(pinia);
 session.user = { id: 'reader', roles: ['LEARNER'], permissions: [] } as never;
 wrapper = mount(ReportDialog, { props: { target: { targetKind: 'RESOURCE', targetId: '12', observedRevisionId: '23' } }, global: { plugins: [pinia] }, attachTo: document.body });
 return session;
}
it('preserves input and reuses the same idempotency key after a failed submission', async () => {
 const request = vi.spyOn(governanceApi, 'report').mockRejectedValueOnce(new Error('Network failed')).mockResolvedValueOnce({ id: '8' } as CommunityReport);
 setup(); await wrapper!.get('textarea').setValue('Please inspect this exact version');
 (wrapper!.get('button[type="submit"]').element as HTMLButtonElement).focus();
 await wrapper!.get('form').trigger('submit'); await flushPromises();
 expect(wrapper!.get('[role="alert"]').text()).toContain('Network failed');
 expect((wrapper!.get('textarea').element as HTMLTextAreaElement).value).toBe('Please inspect this exact version');
 expect(document.activeElement).toBe(wrapper!.get('select').element);
 await wrapper!.get('form').trigger('submit'); await flushPromises();
 expect(request.mock.calls[0][1]).toEqual(request.mock.calls[1][1]);
 expect(request.mock.calls[0][0]).toMatchObject({ targetId: '12', observedRevisionId: '23' });
 expect(wrapper!.emitted('submitted')).toHaveLength(1);
});
it('drops late successful writes when the session changes and restores focus on close', async () => {
 let resolve!: (value: CommunityReport) => void;
 vi.spyOn(governanceApi, 'report').mockImplementation(() => new Promise(r => { resolve = r; }));
 const trigger = document.createElement('button'); document.body.append(trigger); trigger.focus();
 const session = setup(); await wrapper!.get('form').trigger('submit');
 session.user = { id: 'other', roles: ['LEARNER'], permissions: [] } as never; await flushPromises();
 resolve({ id: 'late' } as CommunityReport); await flushPromises();
 expect(wrapper!.emitted('close')).toHaveLength(1); expect(wrapper!.emitted('submitted')).toBeUndefined();
 wrapper!.unmount(); wrapper = undefined; expect(document.activeElement).toBe(trigger);
});
it('invalidates an in-flight write after the target version changes', async () => {
 let resolve!: (value: CommunityReport) => void;
 vi.spyOn(governanceApi, 'report').mockImplementation(() => new Promise(r => { resolve = r; }));
 setup(); await wrapper!.get('form').trigger('submit');
 await wrapper!.setProps({ target: { targetKind: 'RESOURCE', targetId: '12', observedRevisionId: '24' } });
 resolve({ id: 'obsolete' } as CommunityReport); await flushPromises();
 expect(wrapper!.emitted('close')).toHaveLength(1); expect(wrapper!.emitted('submitted')).toBeUndefined();
});
