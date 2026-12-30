import { test, expect } from "@playwright/test";

for (const width of [1366,390]) {
  test("manage draft herb photos at "+width,async ({page})=>{
    await page.setViewportSize({width,height:850});
    const user={id:"11",username:"fixture",nickname:"投稿人",roles:["CONTRIBUTOR"],status:"ACTIVE",permissions:["knowledge:submit"]};
    const draft={id:"45",revisionId:"46",type:"HERB",canonicalName:"示例药",title:"示例药",body:"合成正文",
      aliases:[],tags:[],ingredients:[],relations:[],herb:{},imageIds:[] as string[],
      revisionState:"DRAFT",versionNo:1,lockVersion:2,ownerId:"11",evidence:[]};
    const png=Buffer.from("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=","base64");
    const root="/knowledge/45/versions/46/images";
    await page.route("**/api/v1/**",async route=>{
      const req=route.request(),path=new URL(req.url()).pathname.slice(7);
      let data:unknown={items:[],total:0};
      if(path==="/auth/refresh")data={user,accessToken:"synthetic",expiresIn:600};
      if(path==="/me")data=user;
      if(["/knowledge/categories","/knowledge/tags"].includes(path))data=[];
      if(path==="/knowledge/45/draft")data=draft;
      if(path.startsWith(root+"/"))return route.fulfill({contentType:"image/png",body:png});
      if(path===root){
        const form=await new Response(new Uint8Array(req.postDataBuffer()!),{headers:{"content-type":req.headers()["content-type"]}}).formData();
        expect(form.get("expectedVersion")).toBe(String(draft.lockVersion));
        const idx=draft.lockVersion-2;
        expect(form.get("order")).toBe(["","2,1","2"][idx]);
        expect(form.getAll("files")).toHaveLength(idx===0?2:0);
        draft.imageIds=[["1","2"],["2","1"],["2"]][idx];
        data={imageIds:draft.imageIds,lockVersion:++draft.lockVersion};
      }
      await route.fulfill({json:{code:"OK",data}});
    });
    await page.goto("/contribute/knowledge/45");
    const gallery=page.getByRole("region",{name:"药材图片"});
    const body=page.getByLabel("知识正文");
    await body.fill("未保存的正文");
    const input=gallery.locator('input[type=file]');
    await input.setInputFiles({name:"bad.txt",mimeType:"text/plain",buffer:png});
    await expect(gallery.getByRole("alert")).toBeVisible();
    await input.setInputFiles(["a.png","b.png"].map(name=>({name,mimeType:"image/png",buffer:png})));
    await expect(gallery.locator("img")).toHaveCount(2);
    await gallery.getByText("设为封面").click();
    await expect.poll(()=>draft.lockVersion).toBe(4);
    await gallery.getByRole("button",{name:"放大第1张药材图片"}).click();
    await expect(gallery.locator("dialog img")).toBeVisible();
    await gallery.getByText("关闭大图").click();
    page.once("dialog",d=>d.accept());
    await gallery.getByText("移除").last().click();
    await expect(gallery.locator("img")).toHaveCount(1);
    await expect(body).toHaveValue("未保存的正文");
    expect(await page.evaluate(()=>document.documentElement.scrollWidth)).toBeLessThanOrEqual(width);
  });
}
