import { test, expect } from "@playwright/test";

for(const width of [1366,390]){
  test("confirm composition against draft evidence at "+width, async({page})=>{
    await page.setViewportSize({width,height:850});
    const user={id:"11",username:"fixture",nickname:"投稿人",roles:["CONTRIBUTOR"],status:"ACTIVE",permissions:["knowledge:submit"]};
    const draft={id:"45",revisionId:"46",type:"FORMULA",canonicalName:"示例方",title:"示例方",body:"合成正文",
      aliases:[],tags:[],ingredients:[],relations:[],formula:{originText:"样例出处"},
      revisionState:"DRAFT",versionNo:1,lockVersion:2,ownerId:"11",
      evidence:[{documentId:"9",documentTitle:"示例文献",locationLabel:"卷一",quoteText:"样例甲三钱"}]};
    const herb={canonicalName:"样例甲",resourceId:"100",revisionId:"101",input:"样例甲",matchedBy:"NAME"};
    let saved=false;
    await page.route("**/api/v1/**",async route=>{
      const req=route.request(),path=new URL(req.url()).pathname.slice(7);
      let data:unknown={items:[],total:0};
      if(path==="/auth/refresh")data={user,accessToken:"synthetic",expiresIn:600};
      if(path==="/me")data=user;
      if(["/knowledge/categories","/knowledge/tags"].includes(path))data=[];
      if(path==="/knowledge/45/draft"){
        data=draft;
        if(req.method()==="PATCH"){
          const input=req.postDataJSON();
          expect(input.expectedVersion).toBe(2);
          expect(input.ingredients).toEqual([{herbResourceId:"100",herbRevisionId:"101",doseText:"样甲三钱",role:"UNSPECIFIED",evidenceIndex:0}]);
          expect(input.evidence).toHaveLength(1);
          saved=true;
          data={...draft,ingredients:input.ingredients,lockVersion:3};
        }
      }
      if(path==="/knowledge-imports/formula-drafts/45")data={batchId:"2",rowNo:4,composition:"样甲三钱，未匹配",reference:"《示例文献》卷一"};
      if(path==="/knowledge-imports/formula-preview")data=req.postDataJSON().exact ? {matches:[herb]} : {items:[
        {raw:"样甲三钱",name:"样甲",doseText:"三钱",checkDose:true,matches:[]},
        {raw:"未匹配",name:"未匹配",doseText:"",checkDose:true,matches:[]},
      ]};
      await route.fulfill({json:{code:"OK",data}});
    });
    await page.goto("/contribute/knowledge/45");
    const section=page.getByRole("region",{name:"方剂组成解析"});
    await section.getByText("填入来源搜索框").click();
    await expect(page.getByRole("textbox",{name:"搜索来源"})).toHaveValue("示例文献");
    await section.getByText("解析组成",{exact:true}).click();
    const row=section.locator("article").first();
    await row.getByRole("textbox",{name:"核对药名"}).fill("样例甲");
    await row.getByText("重新匹配").click();
    await row.getByRole("combobox",{name:"本味依据"}).selectOption("0");
    await row.getByRole("checkbox").check();
    expect(await page.evaluate(()=>document.documentElement.scrollWidth-window.innerWidth)).toBeLessThanOrEqual(1);
    await section.getByText("追加已确认的 1 味").click();
    expect(saved).toBe(false);
    await page.getByRole("button",{name:"保存知识草稿",exact:true}).click();
    await expect.poll(()=>saved).toBe(true);
  });
  test("resolve aliases and distinguish formulas at "+width, async({page})=>{
    await page.setViewportSize({width,height:850});
    const user={id:"11",username:"fixture",nickname:"投稿人",roles:["CONTRIBUTOR"],status:"ACTIVE",permissions:["knowledge:submit"]};
    const matches=["甲药","乙药"].map((canonicalName,i)=>({canonicalName,revisionId:String(i+1),resourceId:String(i+21),input:"共称",matchedBy:"ALIAS"}));
    const batch={id:"3",filename:"sample.tsv",total:3,createdAt:"2026-01-01T00:00:00Z"};
    let linked=false, variant="";
    await page.route("**/api/v1/**",async route=>{
      const req=route.request(),path=new URL(req.url()).pathname.slice(7);
      let data:unknown={items:[],total:0};
      if(path==="/auth/refresh")data={user,accessToken:"synthetic",expiresIn:600};
      if(path==="/me")data=user;
      if(path==="/knowledge-imports")data={items:[batch],total:1};
      if(path==="/knowledge-imports/3")data={
        filename:batch.filename,total:3,headers:["名称","组成"],mapping:{fields:["name","composition"]},
        stats:{[linked?"LINKED":"AMBIGUOUS"]:1,CONFLICT:variant?1:2},
        items:[
          {rowNo:1,name:"共称",kind:"HERB",cells:["共称","内容"],version:linked?1:0,issue:linked?"LINKED":"AMBIGUOUS",matches,linked:linked?matches[1]:null},
          {rowNo:2,name:"同方",kind:"FORMULA",cells:["同方","甲"],version:0,issue:variant?"DRAFT":"CONFLICT",draftName:variant,draftId:variant?"33":null},
          {rowNo:3,name:"同方",kind:"FORMULA",cells:["同方","乙"],version:0,issue:"CONFLICT"},
        ],
      };
      if(path.endsWith("/1/decision")){
        expect(req.postDataJSON()).toEqual({action:"LINK",revisionId:"2",expectedVersion:0});
        linked=true;
      }
      if(path.endsWith("/2/formulas"))data={items:[{rowNo:2,composition:"组成甲",reference:"甲书"},{rowNo:3,composition:"组成乙",reference:"乙书"}],published:[],total:2};
      if(path.endsWith("/2/decision")){
        expect(req.postDataJSON()).toEqual({action:"VARIANT",name:"同方·甲书",expectedVersion:0});
        variant="同方·甲书";
      }
      await route.fulfill({json:{code:"OK",data}});
    });
    await page.goto("/contribute/imports");
    await page.getByText(/sample.tsv/).click();
    await expect(page.getByText("确认关联药材")).toBeDisabled();
    await expect(page.getByRole("checkbox")).toHaveCount(0);
    await page.getByRole("radio").last().check();
    await page.getByText("确认关联药材").click();
    await expect(page.getByText("解除关联")).toBeVisible();
    await page.getByText("对照同名方").first().click();
    await expect(page.getByText(/组成乙/)).toBeVisible();
    expect(await page.evaluate(()=>document.documentElement.scrollWidth-window.innerWidth)).toBeLessThanOrEqual(1);
    await page.getByPlaceholder("根据出处或组成填写可区分的名称").fill("同方·甲书");
    await page.getByText("另名生成草稿").click();
    await expect(page.getByText("打开草稿")).toHaveAttribute("href","/contribute/knowledge/33");
  });
  test("private structured import at "+width,async({page})=>{
    await page.setViewportSize({width,height:850});
    const user={id:"1",username:"fixture",nickname:"投稿人",roles:["CONTRIBUTOR"],status:"ACTIVE",permissions:["knowledge:submit"]};
    const headers=["chinese_name","composition","references","",""];
    const cells=["测试方","组成样例","文献样例","",""];
    let writes=0;
    await page.route("**/api/v1/**",async route=>{
      const request=route.request(),path=new URL(request.url()).pathname.slice(7);
      let data:unknown={items:[],total:0};
      if(path==="/auth/refresh")data={user,accessToken:"synthetic",expiresIn:600};
      if(path==="/me")data=user;
      if(path==="/knowledge-imports/preview")data={headers,sample:[cells],total:1};
      if(path==="/knowledge-imports"&&request.method()==="POST"){
        expect(request.postDataBuffer()?.toString()).toContain("composition");
        data={id:"2",reused:false};
      }
      if(path==="/knowledge-imports/2")data={
        filename:"fixture.txt",headers,total:1,stats:{READY:1},
        mapping:{type:"FORMULA",fields:["name","composition","reference","skip","skip"]},
        items:[{rowNo:1,name:cells[0],kind:"FORMULA",issue:"READY",canDraft:true,version:0,cells,body:"组成样例"}],
      };
      if(path==="/knowledge-imports/2/drafts"){
        expect(request.postDataJSON()).toEqual({rows:[1]});
        writes++;
        data={ids:["78"]};
      }
      await route.fulfill({json:{code:"OK",data}});
    });
    await page.goto("/contribute/imports");
    await page.getByLabel("选择结构化文件").setInputFiles({name:"fixture.txt",mimeType:"text/plain",buffer:Buffer.from(headers.join("\t")+"\n"+cells.join("\t"))});
    await expect(page.getByLabel("第 1 列映射")).toHaveValue("name");
    await expect(page.getByLabel("第 2 列映射")).toHaveValue("composition");
    await expect(page.getByLabel("第 4 列映射")).toHaveValue("skip");
    const overflow=()=>page.evaluate(()=>document.documentElement.scrollWidth-window.innerWidth);
    expect(await overflow()).toBeLessThanOrEqual(1);
    await page.getByText("保存到待整理区").click();
    await page.getByText(/核对原始字段/).click();
    await expect(page.getByText("文献样例")).toBeVisible();
    expect(writes).toBe(0);
    await page.getByRole("checkbox").check();
    await page.getByText("确认生成 1 条草稿").click();
    await expect(page.getByText("打开草稿")).toHaveAttribute("href","/contribute/knowledge/78");
    expect(writes).toBe(1);
    expect(await overflow()).toBeLessThanOrEqual(1);
  });
}
