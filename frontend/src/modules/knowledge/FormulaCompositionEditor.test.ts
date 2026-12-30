import { mount,flushPromises } from "@vue/test-utils";
import { describe,it,expect,vi,beforeEach } from "vitest";
import { reactive } from "vue";
import FormulaCompositionEditor from "./FormulaCompositionEditor.vue";
import { blankKnowledge,removeEvidence } from "./editor";
import { get,post } from "./api";
import type { CompositionPart } from "./importBatches";

vi.mock("../../shared/stores/session",()=>({useSessionStore:()=>({user:{id:"7"}})}));
vi.mock("./api",async original=>({...await original<typeof import("./api")>(),get:vi.fn(),post:vi.fn()}));

function part(id:string):CompositionPart {
  const name="样例"+id;
  return {raw:name+"2钱",name,doseText:"2钱",doseValue:2,doseUnit:"钱",checkDose:false,
    matches:[{resourceId:id,revisionId:"v"+id,canonicalName:name,input:name,matchedBy:"NAME"}]};
}
async function setup(){
  const value=reactive(blankKnowledge("FORMULA"));
  value.evidence=[{documentId:"4",quoteText:"甲文"},{documentId:"5",quoteText:"乙文"}];
  const wrapper=mount(FormulaCompositionEditor,{props:{value,resource:"9",disabled:false}});
  await flushPromises();
  const button=(name:string)=>wrapper.findAll("button").find(b=>b.text().includes(name))!;
  await button("解析组成").trigger("click");
  await flushPromises();
  return {wrapper,value,button};
}
beforeEach(()=>{
  vi.mocked(get).mockResolvedValue({batchId:"3",rowNo:2,composition:"样例1、样例2",reference:"《样例书》"});
  vi.mocked(post).mockResolvedValue({items:[part("1"),part("2")]});
});
describe("composition confirmation",()=>{
  it("keeps matching separate from confirmation and appends only selected rows",async()=>{
    const {wrapper,value,button}=await setup();
    const rows=wrapper.findAll("article");
    expect(value.ingredients).toHaveLength(0);
    await wrapper.get(".pair select").setValue("0");
    await button("填入未选").trigger("click");
    await rows[1]!.get("input[type=checkbox]").setValue(true);
    await rows[1]!.findAll("select")[1]!.setValue("1");
    expect(button("追加").attributes("disabled")).toBeDefined();
    await rows[1]!.get("input[type=checkbox]").setValue(true);
    await button("追加").trigger("click");
    expect(value.ingredients).toEqual([{herbResourceId:"2",herbRevisionId:"v2",herbName:"样例2",
      doseValue:2,doseUnit:"钱",doseText:"2钱",role:"UNSPECIFIED",evidenceIndex:1}]);
    expect(rows[1]!.text()).toContain("已有该药材");
    wrapper.unmount();
  });
  it("does not rebind evidence after removal or silently add duplicate herbs",async()=>{
    vi.mocked(post).mockResolvedValueOnce({items:[part("1"),part("1")]});
    const {wrapper,value,button}=await setup();
    await wrapper.get(".pair select").setValue("0");
    await button("填入未选").trigger("click");
    for(const input of wrapper.findAll("input[type=checkbox]"))await input.setValue(true);
    await button("追加").trigger("click");
    expect(value.ingredients).toHaveLength(0);
    expect(wrapper.text()).toContain("重复药材");
    removeEvidence(value,0);
    await flushPromises();
    expect(button("追加").attributes("disabled")).toBeDefined();
    expect(wrapper.findAll("blockquote")).toHaveLength(0);
    wrapper.unmount();
  });
  it("discards a delayed response when the composition is edited",async()=>{
    let finish!:(value:unknown)=>void;
    vi.mocked(post).mockReturnValueOnce(new Promise(resolve=>{finish=resolve;}));
    const {wrapper}=await setup();
    await wrapper.get("textarea").setValue("另一份组成");
    finish({items:[part("1")]});
    await flushPromises();
    expect(wrapper.findAll("article")).toHaveLength(0);
    wrapper.unmount();
  });
});
