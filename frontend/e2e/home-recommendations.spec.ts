import {test,expect} from "@playwright/test";

for(const width of [1366,390]){
  test("homepage recommendations "+width,async({page})=>{
    await page.setViewportSize({width,height:650});
    const user={id:"1",nickname:"读者",username:"fixture",roles:["LEARNER"],permissions:[],status:"ACTIVE"};
    const post={id:"21",resourceType:"ARTICLE",revisionId:"32",section:{name:"读书交流"},title:"如何读懂古籍中的时令记载",summary:"翻阅不同的版本，看看注家如何解释四季变化。",sourceFormat:"PLAIN_TEXT",owner:{id:"2",nickname:"读书人"},likeCount:5,commentCount:3,bookmarkCount:2};
    const discussion={...post,id:"22",resourceType:"POST",title:"大家都怎样做读书笔记？",summary:"分享我整理术语与出处的方式，也想听听大家的经验。"};
    let hidden=false;
    const events:string[]=[];
    await page.route("**/api/v1/**",async route=>{
      const req=route.request(),path=new URL(req.url()).pathname.slice(7);
      let data:unknown={items:[],total:0,page:1,pageSize:20};
      if(path==="/auth/refresh")data={user,accessToken:"synthetic",expiresIn:600};
      if(path==="/me")data=user;
      if(path==="/recommendations")data={requestId:"1",items:[
        ...hidden?[]:[{id:"41",reason:"来自你近期浏览或互动的分区",post}],
        {id:"42",reason:"近期有人阅读或互动",post:discussion}
      ]};
      if(path.startsWith("/recommendation-items/")){
        events.push(path);
        expect(req.postDataJSON().resourceId).toBe(path.includes("/41/")?"21":"22");
        if(path.endsWith("/feedback"))hidden=req.method()==="POST";
      }
      if(path==="/posts")data={items:[{...discussion,title:"最新讨论"}],total:1};
      if(path==="/posts/21")data={...post,body:"示例正文",capabilities:{},topics:[],references:[]};
      await route.fulfill({json:{code:"OK",data}});
    });
    await page.goto("/");
    const card=page.locator(".home-community-list article").first();
    await expect(card).toContainText(post.title);
    if(width===390)expect(events).toEqual([]);
    await card.scrollIntoViewIfNeeded();
    await expect.poll(()=>events.includes("/recommendation-items/41/exposures")).toBe(true);
    expect(await page.evaluate(()=>document.documentElement.scrollWidth)).toBeLessThanOrEqual(width);
    await page.getByRole("button",{name:"不感兴趣："+post.title}).click();
    await expect(page.getByText(post.title)).toHaveCount(0);
    await page.getByRole("button",{name:"撤销",exact:true}).click();
    await expect(card).toContainText(post.title);
    await page.locator(".home-feed-heading").getByText("最新",{exact:true}).click();
    await expect(card).toContainText("最新讨论");
    await page.getByRole("button",{name:"为你推荐"}).click();
    await page.getByRole("link",{name:post.title}).click();
    await expect(page).toHaveURL(/community\/posts\/21$/);
    expect(events.filter(e=>e.endsWith("/clicks"))).toEqual(["/recommendation-items/41/clicks"]);
  });
}
