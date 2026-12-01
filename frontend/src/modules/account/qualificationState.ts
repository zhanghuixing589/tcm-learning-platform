import type { RoleApplication, User } from '../../shared/api/types';

// Display only. The server's existing role/permission checks remain authoritative.
export function qualificationState(user: User | null, latest: RoleApplication | null) {
  if (user?.roles.includes('CONTRIBUTOR')) return {
    state: 'granted', label: '已获得资格', action: '查看资格与申请记录',
    description: '你已获得内容贡献资格，请通过工作空间开展内容贡献。',
  };
  if (latest?.status === 'PENDING') return {
    state: 'pending', label: '审核中', action: '查看审核进度',
    description: '申请已提交，等待管理员处理。可查看申请说明及审核进度。',
  };
  if (latest?.status === 'REJECTED') return {
    state: 'rejected', label: '审核未通过', action: '查看结果并重新申请',
    description: '本次申请未通过，请查看处理意见，完善说明后可重新申请。',
  };
  if (latest?.status === 'APPROVED') return {
    state: 'revoked', label: '资格已撤销', action: '查看记录并重新申请',
    description: '历史申请已通过，但当前已不持有贡献资格；可查看记录并重新申请。',
  };
  return {
    state: 'unqualified', label: '申请贡献资格', action: latest ? '查看记录并申请' : '申请贡献资格',
    description: '当前尚未获得贡献资格。如希望整理来源、分享内容，可提交资格申请。',
  };
}
