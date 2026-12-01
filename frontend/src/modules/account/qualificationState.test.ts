import { expect, it } from 'vitest';
import { qualificationState } from './qualificationState';
import type { RoleApplication, User } from '../../shared/api/types';

it.each([
  [[], null, '申请贡献资格'],
  [[], 'PENDING', '审核中'],
  [[], 'REJECTED', '审核未通过'],
  [['CONTRIBUTOR'], 'APPROVED', '已获得资格'],
  [['CONTRIBUTOR'], null, '已获得资格'],
  [[], 'APPROVED', '资格已撤销'],
  [[], 'WITHDRAWN', '申请贡献资格'],
  [['CONTRIBUTOR'], 'REJECTED', '已获得资格'],
] as const)('uses the current role and latest application: %j %s', (roles, status, label) => {
  expect(qualificationState({roles: [...roles]} as User, status ? {status} as RoleApplication : null).label).toBe(label);
});
