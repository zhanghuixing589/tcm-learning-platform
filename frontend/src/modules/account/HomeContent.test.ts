import { recommendations } from "./homeRecommendations";
import { beforeEach, afterEach, expect, it, vi } from "vitest";
import { flushPromises, mount } from "@vue/test-utils";
import { createPinia, setActivePinia } from "pinia";
import { useSessionStore } from "../../shared/stores/session";
import { stageApi } from "../knowledge/api";
import { communityApi } from "../community/api";
import type { User, Page } from "../../shared/api/types";
import type { KnowledgeSummary } from "../knowledge/api";
import HomeContent from "./HomeContent.vue";
import type { Post } from "../community/types";

beforeEach(() => {vi.spyOn(recommendations,"discover").mockRejectedValue(new Error("recommendations offline"))});
afterEach(() => vi.restoreAllMocks());
const user = { id: "1", nickname: "学习者", permissions: [] } as unknown as User;
function setup(signedIn = true) {
  const pinia = createPinia(); setActivePinia(pinia);
  const session = useSessionStore(); session.user = signedIn ? user : null;
  const wrapper = mount(HomeContent, { global: { plugins: [pinia], stubs: { RouterLink: { props: ["to"], template: '<a :href="to"><slot /></a>' } } } });
  return { wrapper, session };
}
it("does not request protected content for a guest", async () => {
  const knowledge = vi.spyOn(stageApi, "knowledge");
  const posts = vi.spyOn(communityApi, "posts");
  const { wrapper } = setup(false); await flushPromises();
  expect(knowledge).not.toHaveBeenCalled(); expect(posts).not.toHaveBeenCalled();
  expect(wrapper.text()).toContain("登录后阅读"); wrapper.unmount();
});
it("filters knowledge through the real API and discards an older category response", async () => {
  let old!: (value: Page<KnowledgeSummary>) => void;
  const request = vi.spyOn(stageApi, "knowledge").mockImplementationOnce(() => new Promise(done => { old = done; })).mockResolvedValue({ items: [{ id: "22", title: "方剂筛选结果", type: "FORMULA", versionNo: 1 }] } as Page<KnowledgeSummary>);
  vi.spyOn(communityApi, "posts").mockResolvedValue({ items: [] } as never);
  const { wrapper } = setup();
  await wrapper.get('button[data-type="FORMULA"]').trigger('click'); await flushPromises();
  expect(request).toHaveBeenLastCalledWith({ page: 1, type: "FORMULA" });
  old({ items: [{ id: "11", title: "旧分类结果", type: "HERB" }] } as Page<KnowledgeSummary>); await flushPromises();
  expect(wrapper.text()).toContain("方剂筛选结果"); expect(wrapper.text()).not.toContain("旧分类结果"); wrapper.unmount();
});
it('renders distinct theme covers for same-type knowledge from the real list response',async()=>{
  vi.spyOn(stageApi,'knowledge').mockResolvedValue({items:['682','675','668'].map(id=>({id,type:'CONCEPT',canonicalName:'概念'+id,title:'条目'+id,versionNo:1}))} as Page<KnowledgeSummary>);
  vi.spyOn(communityApi,'posts').mockResolvedValue({items:[]} as never);
  const {wrapper}=setup();await flushPromises();
  const images=wrapper.findAll('.home-entry-art img');
  expect(images).toHaveLength(3);expect(new Set(images.map(img=>img.attributes('src'))).size).toBe(3);
  expect(wrapper.findAll('.home-cover-label').every(label=>label.text()==='主题配图')).toBe(true);
  wrapper.unmount();
});
it('keeps knowledge readable when a cover fails and recovers when the image changes',async()=>{
  vi.spyOn(stageApi,'knowledge').mockResolvedValueOnce({items:[{id:'1',type:'CONCEPT',title:'可阅读的知识',versionNo:1}]} as Page<KnowledgeSummary>)
    .mockResolvedValueOnce({items:[{id:'1',type:'HERB',canonicalName:'未知药材',title:'可阅读的知识',versionNo:1}]} as Page<KnowledgeSummary>);
  vi.spyOn(communityApi,'posts').mockResolvedValue({items:[]} as never);
  const {wrapper}=setup();await flushPromises();
  await wrapper.get('.home-entry-art img').trigger('error');
  expect(wrapper.get('.home-entry-art-failed').text()).toContain('图片暂不可用');
  expect(wrapper.find('a[href="/knowledge/1"]').exists()).toBe(true);
  await wrapper.get('button[data-type="HERB"]').trigger('click');await flushPromises();
  expect(wrapper.find('.home-entry-art img').exists()).toBe(true);
  expect(wrapper.find('.home-entry-art-failed').exists()).toBe(false);
  wrapper.unmount();
});
it("retains knowledge when the independent community preview fails", async () => {
  vi.spyOn(stageApi, "knowledge").mockResolvedValue({ items: [{ id: "11", title: "公开知识", type: "HERB", versionNo: 2, summary: "可核对的内容" }] } as Page<KnowledgeSummary>);
  vi.spyOn(communityApi, "posts").mockRejectedValue(new Error("offline"));
  const { wrapper } = setup(); await flushPromises();
  expect(wrapper.text()).toContain("公开知识"); expect(wrapper.text()).toContain("社区内容暂未加载");
  expect(wrapper.find('a[href="/knowledge/11"]').exists()).toBe(true); wrapper.unmount();
});
it("discards in-flight results after sign-out", async () => {
  let resolve!: (value: Page<KnowledgeSummary>) => void;
  vi.spyOn(stageApi, "knowledge").mockImplementation(() => new Promise((done) => { resolve = done; }));
  vi.spyOn(communityApi, "posts").mockResolvedValue({ items: [] } as never);
  const { wrapper, session } = setup();
  session.user = null; await flushPromises();
  resolve({ items: [{ id: "1", title: "旧会话内容", type: "HERB" }] } as Page<KnowledgeSummary>);
  await flushPromises();
  expect(wrapper.text()).not.toContain("旧会话内容"); expect(wrapper.text()).toContain("登录后阅读"); wrapper.unmount();
});
it("shows honest empty states without fabricated recommendations", async () => {
  vi.spyOn(stageApi, "knowledge").mockResolvedValue({ items: [] } as never);
  vi.spyOn(communityApi, "posts").mockResolvedValue({ items: [] } as never);
  const { wrapper } = setup(); await flushPromises();
  expect(wrapper.text()).toContain("知识目录正在积累"); expect(wrapper.text()).toContain("还没有公开内容"); wrapper.unmount();
});

it("renders community without waiting for an unresolved knowledge request", async () => {
  vi.spyOn(stageApi, "knowledge").mockImplementation(() => new Promise(() => {}));
  vi.spyOn(communityApi, "posts").mockResolvedValue({ items: [{id: "9", title: "社区先到", section: {name: "学习交流"}, owner: {nickname: "作者"}, resourceType: "ARTICLE", commentCount: 2, likeCount: 3, bookmarkCount: 1}] } as never);
  const { wrapper } = setup(); await flushPromises();
  expect(wrapper.text()).toContain("社区先到");
  expect(wrapper.text()).toContain("3 个赞"); wrapper.unmount();
});
it("retries knowledge without clearing or reloading the successful community", async () => {
  vi.spyOn(stageApi, "knowledge").mockRejectedValueOnce(new Error('offline')).mockResolvedValue({items: []} as never);
  const posts = vi.spyOn(communityApi, "posts").mockResolvedValue({items: []} as never);
  const {wrapper} = setup(); await flushPromises();
  await wrapper.get('.discovery-knowledge .text-button').trigger('click'); await flushPromises();
  expect(posts).toHaveBeenCalledTimes(1);
  expect(wrapper.text()).toContain("知识目录正在积累"); wrapper.unmount();
});

it("discards both previews from a previous account after switching users", async () => {
  let oldKnowledge!: (value: Page<KnowledgeSummary>) => void;
  let oldPosts!: (value: Page<Post>) => void;
  vi.spyOn(stageApi, "knowledge").mockImplementationOnce(() => new Promise(done => { oldKnowledge = done; })).mockResolvedValue({ items: [] } as never);
  vi.spyOn(communityApi, "posts").mockImplementationOnce(() => new Promise(done => { oldPosts = done; })).mockResolvedValue({ items: [] } as never);
  const {wrapper, session} = setup();
  // Allow the first recommendation failure to start the first account's latest-feed request.
  await flushPromises();
  expect(communityApi.posts).toHaveBeenCalledTimes(1);
  session.user = {...user, id: "2"}; await flushPromises();
  oldKnowledge({ items: [{ id: "1", title: "上一账号知识", type: "HERB" }] } as Page<KnowledgeSummary>);
  oldPosts({ items: [{ id: "8", title: "上一账号帖子", section: {name: "旧分区"}, owner: {id: "1", nickname: "旧作者"}, resourceType: "POST" }] } as Page<Post>);
  await flushPromises();
  expect(wrapper.text()).not.toContain("上一账号");
  expect(wrapper.text()).toContain("知识目录正在积累");
  expect(wrapper.text()).toContain("还没有公开内容"); wrapper.unmount();
});

it.each([
  ['MARKDOWN', '## 重点\n\n**学习** [来源](https://example.org) ![图注](https://example.org/image.webp)', '重点 学习 来源 图注'],
  ['PLAIN_TEXT', '# 原始标题 **原始内容**', '# 原始标题 **原始内容**'],
] as const)('uses the community excerpt rules for %s summaries and real author/interaction links', async (format, summary, text) => {
  vi.spyOn(stageApi, 'knowledge').mockResolvedValue({items: []} as never);
  vi.spyOn(communityApi, 'posts').mockResolvedValue({items: [{
    id: '9', resourceType: 'ARTICLE', title: '学习记录', summary, sourceFormat: format,
    section: {name: '学习交流'}, owner: {id: '7', nickname: '作者', avatarUrl: null},
    commentCount: 2, likeCount: 3, bookmarkCount: 1,
  }]} as never);
  const {wrapper} = setup(); await flushPromises();
  expect(wrapper.get('.home-post-summary').text()).toBe(text);
  expect(wrapper.find('.home-post-summary img').exists()).toBe(false);
  expect(wrapper.get('.home-post-author').attributes('href')).toBe('/users/7');
  expect(wrapper.get('.home-post-stats a').attributes('href')).toBe('/community/posts/9#community-comments-9');
  expect(wrapper.get('.home-post-stats').text()).toContain('3 个赞');
  expect(wrapper.get('.home-post-stats').text()).toContain('1 人收藏'); wrapper.unmount();
});

it("renders real picks without counting an API response as exposure", async()=>{
  vi.spyOn(stageApi,"knowledge").mockResolvedValue({items:[]} as never);
  const newest=vi.spyOn(communityApi,"posts").mockResolvedValue({items:[]} as never);
  vi.mocked(recommendations.discover).mockResolvedValue([{id:"50", reason:"与你近期关注的主题相关",post:{
    id:"91",title:"推荐样例",resourceType:"POST",owner:{id:"2",nickname:"发布者"},section:{name:"交流"}
  } as Post}]);
  const record=vi.spyOn(recommendations,"record").mockResolvedValue(undefined);
  const {wrapper}=setup();
  await flushPromises();
  expect(wrapper.text()).toContain("与你近期关注的主题相关");
  expect(record).not.toHaveBeenCalled();
  expect(newest).not.toHaveBeenCalled();
  await wrapper.get(".home-feed-heading button:last-child").trigger("click");
  await flushPromises();
  expect(newest).toHaveBeenCalledWith({page:1,sort:"NEWEST"});
  expect(wrapper.text()).not.toContain("推荐样例");
  wrapper.unmount();
});

it("does not leak prior recommendations or fall back to latest when the list is empty",async()=>{
  vi.spyOn(stageApi,"knowledge").mockResolvedValue({items:[]} as never);
  const newest=vi.spyOn(communityApi,"posts");
  let resolve!:(items:Awaited<ReturnType<typeof recommendations.discover>>)=>void;
  vi.mocked(recommendations.discover).mockImplementationOnce(()=>new Promise(done=>{resolve=done})).mockResolvedValue([]);
  const {session,wrapper}=setup();
  session.user={...user,id:"32"};
  await flushPromises();
  resolve([{id:"9",reason:"旧推荐",post:{id:"17",title:"旧文章"} as Post}]);
  await flushPromises();
  expect(wrapper.text()).not.toContain("旧文章");
  expect(wrapper.text()).toContain("暂时没有合适的推荐");
  expect(newest).not.toHaveBeenCalled();
  wrapper.unmount();
});
