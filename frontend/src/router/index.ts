import {opsPermissions} from '../modules/messaging/operations'
import { createRouter, createWebHistory } from "vue-router";
import { useSessionStore } from "../shared/stores/session";
import { canEnter } from "./access";
import PortalLayout from "../app/PortalLayout.vue";
import AdminLayout from "../app/AdminLayout.vue";

export const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: "/",
      component: PortalLayout,
      children: [
        {path:'community/circles',component:()=>import('../modules/community/CircleDirectoryView.vue'),meta:{requiresAuth:true,title:'专题圈'}},
        {path:'community/circles/new',component:()=>import('../modules/community/CircleApplyView.vue'),meta:{permission:'community:post',title:'申请建圈'}},
        {path:'community/circles/:circleId/edit',component:()=>import('../modules/community/CircleApplyView.vue'),meta:{permission:'community:post',title:'维护圈子'}},
        {path:'community/circles/:circleId',component:()=>import('../modules/community/CircleDetailView.vue'),meta:{requiresAuth:true,title:'专题圈'}},
        {path:'account/community/circle-applications',component:()=>import('../modules/community/CircleApplicationsView.vue'),meta:{requiresAuth:true,title:'我的圈子申请'}},
        {path:'account/community/circle-applications/:applicationId',component:()=>import('../modules/community/CircleApplicationsView.vue'),meta:{requiresAuth:true,title:'圈子申请'}},
        {path:'community/governance/circle-applications',component:()=>import('../modules/community/CircleApplicationsView.vue'),props:{internal:true},meta:{permission:'community:section:govern',title:'圈子申请待办'}},
        {path:'community/governance/circle-applications/:applicationId',component:()=>import('../modules/community/CircleApplicationsView.vue'),props:{internal:true},meta:{permission:'community:section:govern',title:'圈子申请处理'}},
        {path:'admin/community/circle-policies',component:()=>import('../modules/community/CirclePolicyView.vue'),meta:{permission:'community:risk-policy:manage',title:'专题圈政策'}},
        {path:'account/community/risks',component:()=>import('../modules/community/RiskListView.vue'),meta:{requiresAuth:true,title:'我的提交检查'}},
        {path:'account/community/risks/:evaluationId',component:()=>import('../modules/community/RiskDetailView.vue'),meta:{requiresAuth:true,title:'提交检查详情'}},
        {path:'community/governance/risks',component:()=>import('../modules/community/RiskListView.vue'),props:{internal:true},meta:{permission:'community:case:manage',title:'风险核查待办'}},
        {path:'community/governance/risks/:evaluationId',component:()=>import('../modules/community/RiskDetailView.vue'),props:{internal:true},meta:{permission:'community:case:manage',title:'固定版本核查'}},
        { path: 'account/reports', component: () => import('../modules/community/MyReportsView.vue'), meta: { requiresAuth: true, title: '我的举报' } },
        { path: 'account/reports/:reportId', component: () => import('../modules/community/MyReportsView.vue'), meta: { requiresAuth: true, title: '举报记录' } },
        { path: 'community/governance/cases', component: () => import('../modules/community/governance/CasesView.vue'), meta: { anyPermissions: ['community:case:manage','community:appeal:review'], title: '治理待办' } },
        { path: 'community/governance/cases/:caseId', component: () => import('../modules/community/governance/CaseView.vue'), meta: { anyPermissions: ['community:case:manage','community:appeal:review'], title: '举报案件' } },
        { path: 'account/community/cases', component: () => import('../modules/community/MyCasesView.vue'), meta: { requiresAuth:true,title:'我的社区案件' } },
        { path: 'account/community/cases/:caseId', component: () => import('../modules/community/MyCasesView.vue'), meta: { requiresAuth:true,title:'案件结果与申请' } },
        { path: 'messages/notifications/:category(interaction|comments|reactions|follows|mentions|system|business)?', component: () => import('../modules/account/NotificationsView.vue'), meta: {requiresAuth:true,title:'通知中心'} },
        { path: 'account/notifications', component: () => import('../modules/account/NotificationsView.vue'), meta: { requiresAuth:true,title:'消息通知' } },
        { path: 'messages', redirect: '/messages/chats' },
        { path: 'messages/chats/:conversationId?', component: () => import('../modules/messaging/DirectView.vue'), meta: { requiresAuth:true,title:'私信' } },
        { path: 'messages/requests', component: () => import('../modules/messaging/DirectView.vue'), meta: { requiresAuth:true,title:'陌生人消息' } },
        { path: 'messages/operations', component: () => import('../modules/messaging/MessageOperations.vue'), meta: { anyPermissions:opsPermissions,title:'消息运营' } },
        { path: 'messages/cases', component: () => import('../modules/messaging/CasesView.vue'), meta: { requiresAuth:true,title:'私信举报与处罚' } },
        { path: 'messages/settings', alias: '/messages/settings/blocks', component: () => import('../modules/messaging/DirectView.vue'), meta: { requiresAuth:true,title:'私信设置' } },
        {
          path: "",
          component: () => import("../modules/account/HomeView.vue"),
          meta: { title: "学习门户" },
        },
        {
          path: "login",
          component: () => import("../modules/account/AuthView.vue"),
          props: { register: false },
          meta: { title: "登录" },
        },
        {
          path: "register",
          component: () => import("../modules/account/AuthView.vue"),
          props: { register: true },
          meta: { title: "注册" },
        },
        {
          path: "account",
          component: () => import("../modules/account/AccountView.vue"),
          meta: { requiresAuth: true, title: "个人中心" },
        },
        {
          path: "account/settings",
          redirect: { path: "/account", query: { section: "profile" } },
          meta: { requiresAuth: true, title: "编辑个人资料" },
        },
        {
          path: "account/posts/:articleId",
          name: "own-post",
          component: () =>
            import("../modules/community/DiscussionEditorView.vue"),
          meta: { requiresAuth: true, title: "我的讨论" },
        },
        {
          path: "account/articles/:articleId",
          component: () => import("../modules/account/ArticleEditorView.vue"),
          meta: { requiresAuth: true, title: "发表内容" },
        },
        {
          path: "users/:userId",
          component: () => import("../modules/account/PublicProfileView.vue"),
          meta: { requiresAuth: true, title: "用户主页" },
        },
        {
          path: "resources/:resourceId",
          component: () => import("../modules/account/ResourceView.vue"),
          meta: { requiresAuth: true, title: "内容详情" },
        },
        {
          path: "community",
          component: () => import("../modules/community/CommunityListView.vue"),
          meta: { requiresAuth: true, title: "科普社区" },
        },
        {
          path: "community/topics/:topicId",
          component: () => import("../modules/community/CommunityTopicView.vue"),
          meta: { requiresAuth: true, title: "社区话题" },
        },
        {
          path: "community/sections/:sectionId",
          component: () =>
            import("../modules/community/CommunitySectionView.vue"),
          meta: { requiresAuth: true, title: "社区分区" },
        },
        {
          path: "community/posts/new",
          component: () =>
            import("../modules/community/DiscussionEditorView.vue"),
          meta: {
            requiresAuth: true,
            permission: "community:post",
            title: "发布讨论",
          },
        },
        {
          path: "community/posts/:resourceId",
          component: () =>
            import("../modules/community/CommunityDetailView.vue"),
          meta: { requiresAuth: true, title: "社区内容" },
        },
        {
          path: "applications",
          component: () => import("../modules/account/ApplicationsView.vue"),
          meta: { requiresAuth: true, title: "贡献资格" },
        },
        {
          path: "search",
          component: () => import("../modules/search/SearchView.vue"),
          meta: { requiresAuth: true, title: "全站搜索" },
        },
        {
          path: "science",
          component: () => import("../modules/knowledge/ScienceCenterView.vue"),
          meta: { requiresAuth: true, title: "科普中心" },
        },
        { path: "science/contributions", component: () => import("../modules/knowledge/ScienceContributionsView.vue"), meta: { requiresAuth: true, title: "我的科普投稿" } },
        { path: "science/contributions/new", component: () => import("../modules/knowledge/ScienceEditorView.vue"), meta: { requiresAuth: true, permission: "science:submit", title: "投稿科普资源" } },
        { path: "science/contributions/:id/edit", component: () => import("../modules/knowledge/ScienceEditorView.vue"), meta: { requiresAuth: true, permission: "science:submit", title: "创建科普修订" } },
        { path: "science/resources/:id", component: () => import("../modules/knowledge/ScienceOverviewView.vue"), meta: { requiresAuth: true, title: "科普资料" } },
        { path: "science/operations", component: () => import("../modules/knowledge/ScienceOperationsView.vue"), meta: { requiresAuth: true, permission: "science:review", title: "科普运营" } },
        { path: "science/cases", component: () => import("../modules/knowledge/ScienceCasesView.vue"), meta: { requiresAuth: true, title: "科普复核事项" } },
        {
          path: "qa",
          component: () => import("../modules/qa/QaView.vue"),
          meta: { requiresAuth: true, permission: "qa:ask", title: "知识问答" },
        },
        {
          path: "knowledge",
          component: () => import("../modules/knowledge/KnowledgeListView.vue"),
          meta: { requiresAuth: true, title: "知识中心" },
        },
        {
          path: "knowledge/:id",
          component: () =>
            import("../modules/knowledge/KnowledgeDetailView.vue"),
          meta: { requiresAuth: true, title: "知识详情" },
        },
        {
          path: "formulas/compare",
          component: () =>
            import("../modules/knowledge/FormulaCompareView.vue"),
          meta: { requiresAuth: true, title: "方剂比较" },
        },
        {
          path: "sources/:id",
          component: () =>
            import("../modules/knowledge/SourceOverviewView.vue"),
          meta: { requiresAuth: true, title: "来源追溯" },
        },
        {
          path: "sources/:id/read",
          component: () => import("../modules/knowledge/SourceReaderView.vue"),
          meta: { requiresAuth: true, title: "来源阅读" },
        },
        {
          path: "knowledge/:id/versions/:revisionId/evidence/:evidenceId",
          component: () =>
            import("../modules/knowledge/EvidencePreviewView.vue"),
          meta: { requiresAuth: true, title: "核对来源引文" },
        },
        {
          path: "contribute/sources/books",
          component: () => import("../modules/knowledge/BookImportView.vue"),
          meta: { requiresAuth: true, permission: "source:submit", title: "古籍导入" },
        },
        {
          path: "contribute/sources/new",
          component: () => import("../modules/knowledge/SourceWizardView.vue"),
          meta: {
            requiresAuth: true,
            permission: "source:submit",
            title: "上传来源资料",
          },
        },
        {
          path: "contribute/sources/:id/edit",
          component: () => import("../modules/knowledge/SourceWizardView.vue"),
          meta: {
            requiresAuth: true,
            permission: "source:submit",
            title: "编辑来源书目",
          },
        },
        {
          path: "contribute/proposals/:id",
          component: () =>
            import("../modules/knowledge/KnowledgeProposalView.vue"),
          meta: {
            requiresAuth: true,
            permission: "knowledge:submit",
            title: "知识修订建议",
          },
        },
        {
          path: "contribute",
          component: () => import("../modules/knowledge/WorkbenchView.vue"),
          meta: { requiresAuth: true, title: "贡献工作台" },
        },
        {
          path: "contribute/sources/:id",
          component: () =>
            import("../modules/knowledge/SourceOverviewView.vue"),
          meta: {
            requiresAuth: true,
            permission: "source:submit",
            title: "来源资料",
          },
        },
        {
          path: "contribute/knowledge/:id",
          component: () =>
            import("../modules/knowledge/KnowledgeEditorView.vue"),
          meta: {
            requiresAuth: true,
            permission: "knowledge:submit",
            title: "知识稿件",
          },
        },
        {
          path: "contribute/imports",
          component: () => import("../modules/knowledge/ImportBatchesView.vue"),
          meta: { requiresAuth: true, permission: "knowledge:submit", title: "结构化导入" },
        },
        {
          path: "contribute/import",
          component: () => import("../modules/knowledge/ImportView.vue"),
          meta: {
            requiresAuth: true,
            permission: "knowledge:submit",
            title: "批量导入草稿",
          },
        },
        {
          path: "reviews",
          component: () => import("../modules/knowledge/ReviewsView.vue"),
          meta: {
            requiresAuth: true,
            anyPermissions: ["source:review", "knowledge:review", "community:article:history", "science:review", "science:professional:review"],
            title: "内容审核",
          },
        },
        {
          path: "reviews/:id",
          component: () => import("../modules/knowledge/ReviewView.vue"),
          meta: {
            requiresAuth: true,
            anyPermissions: ["source:review", "knowledge:review", "community:article:history", "science:review", "science:professional:review"],
            title: "审核详情",
          },
        },
        {
          path: "personal-library",
          component: () => import("../modules/account/StatusView.vue"),
          props: { title: "个人知识库", message: "个人知识库暂未开放。这里将作为独立的个人知识空间。" },
          meta: { requiresAuth: true, title: "个人知识库" },
        },
        {
          path: "learning",
          component: () => import("../modules/learning/LearningView.vue"),
          meta: { requiresAuth: true, title: "阅读自测" },
        },
        {
          path: "forbidden",
          component: () => import("../modules/account/StatusView.vue"),
          props: {
            title: "暂时无法访问",
            message: "当前账号没有此页面所需的管理权限。",
          },
          meta: { title: "无访问权限" },
        },
        {
          path: ":pathMatch(.*)*",
          component: () => import("../modules/account/StatusView.vue"),
          props: {
            title: "没有找到这个页面",
            message: "请检查地址，或回到学习门户继续。",
          },
          meta: { title: "页面不存在" },
        },
      ],
    },
    {
      path: "/admin",
      component: AdminLayout,
      meta: { requiresAuth: true },
      children: [
        {path:'community/governance-policies',component:()=>import('../modules/community/GovernancePolicyView.vue'),meta:{permission:'community:risk-policy:manage',title:'社区风险规则'}},
        {
          path: "stickers",
          component: () => import("../modules/messaging/StickerAdmin.vue"),
          meta: { permission: "message:sticker:manage", title: "系统表情" },
        },
        {
          path: "community/topics",
          component: () => import("../modules/community/CommunityTopicsAdminView.vue"),
          meta: { permission: "community:topic:manage", title: "社区话题管理" },
        },
        {
          path: "knowledge/categories",
          component: () =>
            import("../modules/knowledge/KnowledgeTaxonomyAdminView.vue"),
          meta: {
            permission: "knowledge:taxonomy:manage",
            title: "知识目录与标签",
          },
        },
        {
          path: "applications",
          component: () => import("../modules/admin/AdminApplicationsView.vue"),
          meta: { permission: "system:user:manage", title: "资格申请管理" },
        },
        {
          path: "professional",
          component: () => import("../modules/admin/AdminProfessionalView.vue"),
          meta: { permission: "system:role:manage", title: "专业资格与领域" },
        },
        {
          path: "users",
          component: () => import("../modules/admin/AdminUsersView.vue"),
          meta: { permission: "system:user:manage", title: "用户管理" },
        },
        {
          path: "jobs",
          component: () => import("../modules/knowledge/JobsView.vue"),
          meta: { permission: "system:job:manage", title: "技术任务" },
        },
        {
          path: "community/sections",
          component: () =>
            import("../modules/community/CommunitySectionsAdminView.vue"),
          meta: { permission: "community:section:manage", title: "分区管理" },
        },
        {
          path: "community/quotas",
          component: () =>
            import("../modules/community/CommunityQuotasAdminView.vue"),
          meta: { permission: "community:quota:manage", title: "正文扩容审批" },
        },
        {
          path: "community/policies",
          component: () =>
            import("../modules/community/CommunityPoliciesAdminView.vue"),
          meta: {
            permission: "community:section:manage",
            title: "社区文本政策",
          },
        },
      ],
    },
  ],
});
router.beforeEach(async (to) => {
  const session = useSessionStore();
  await session.initialize();
  if (!canEnter(to.meta, session.user))
    return session.user
      ? "/forbidden"
      : { path: "/login", query: { redirect: to.fullPath } };
  if (to.path === "/admin" || to.path === "/admin/") {
    const permissions = session.user?.permissions ?? [];
    if (permissions.includes("system:user:manage"))
      return "/admin/applications";
    if (permissions.includes("community:section:manage"))
      return "/admin/community/sections";
    if (permissions.includes("community:quota:manage"))
      return "/admin/community/quotas";
    if (permissions.includes("knowledge:taxonomy:manage"))
      return "/admin/knowledge/categories";
    if (permissions.includes("community:risk-policy:manage")) return "/admin/community/governance-policies";
    if (permissions.includes("system:job:manage")) return "/admin/jobs";
    if (permissions.includes("community:topic:manage")) return "/admin/community/topics";
    if (permissions.includes("message:sticker:manage")) return "/admin/stickers";
    return "/forbidden";
  }
  return true;
});
router.afterEach((to) => {
  document.title = `${to.meta.title || "学习门户"} · 中医科普学习平台`;
});
