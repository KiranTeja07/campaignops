import { CampaignDetail, CampaignSummary, FormTemplate, Page, UserView } from '../app/core/models';

export const ALICE: UserView = {
  id: 2,
  username: 'alice',
  displayName: 'Alice Fernandes',
  email: 'alice@example.com',
  roles: ['REQUESTER'],
  approverGroups: [],
};

export const CAROL: UserView = {
  id: 5,
  username: 'carol',
  displayName: 'Carol Chen',
  email: 'carol@example.com',
  roles: ['APPROVER'],
  approverGroups: ['FINANCE'],
};

/** Stores a non-expired session so AuthService restores it on construction. */
export function signIn(user: UserView, token = 'test-token'): void {
  const expiresAt = new Date(Date.now() + 60 * 60 * 1000).toISOString();
  localStorage.setItem('campaignops.session', JSON.stringify({ token, expiresAt, user }));
}

export function signOut(): void {
  localStorage.removeItem('campaignops.session');
}

export const EMAIL_TEMPLATE: FormTemplate = {
  id: 1,
  code: 'EMAIL',
  name: 'Email campaign',
  description: 'Email blast',
  active: true,
  version: 1,
  updatedAt: '2026-01-01T00:00:00Z',
  fields: [
    { key: 'audienceSegment', label: 'Audience segment', type: 'SELECT', required: true, options: ['NEW_CUSTOMERS', 'LOYAL'] },
    { key: 'subjectLine', label: 'Subject line', type: 'TEXT', required: true, maxLength: 120 },
    { key: 'sendVolume', label: 'Send volume', type: 'NUMBER', required: true, min: 1000, max: 5000000 },
    { key: 'abTest', label: 'A/B test', type: 'CHECKBOX', required: false },
  ],
};

export function summary(overrides: Partial<CampaignSummary> = {}): CampaignSummary {
  return {
    id: 1,
    reference: 'CMP-00001',
    title: 'Spring Loyalty Email',
    typeCode: 'EMAIL',
    typeName: 'Email campaign',
    status: 'SUBMITTED',
    ownerUsername: 'alice',
    ownerName: 'Alice Fernandes',
    budget: 75000,
    region: 'EU',
    priority: 'HIGH',
    startDate: '2026-03-01',
    endDate: '2026-03-31',
    progress: 0,
    pendingApprovalGroups: ['FINANCE'],
    updatedAt: '2026-02-01T10:00:00Z',
    ...overrides,
  };
}

export function page<T>(content: T[], overrides: Partial<Page<T>> = {}): Page<T> {
  return { content, page: 0, size: 10, totalElements: content.length, totalPages: 1, ...overrides };
}

export function detail(overrides: Partial<CampaignDetail> = {}): CampaignDetail {
  const { pendingApprovalGroups: _ignored, ...base } = summary();
  return {
    ...base,
    description: 'Quarterly loyalty push',
    formData: { audienceSegment: 'LOYAL', subjectLine: 'We miss you', sendVolume: 20000, abTest: true },
    submissionRound: 1,
    version: 3,
    createdAt: '2026-01-15T09:00:00Z',
    submittedAt: '2026-01-16T09:00:00Z',
    approvedAt: null,
    completedAt: null,
    approvals: [
      {
        id: 10, round: 1, stepOrder: 1, approverGroup: 'MARKETING', ruleName: 'Marketing review', status: 'APPROVED',
        decidedBy: 'bob', decidedAt: '2026-01-17T09:00:00Z', comment: 'Looks good', active: false,
      },
      {
        id: 11, round: 1, stepOrder: 2, approverGroup: 'FINANCE', ruleName: 'Budget over 50k', status: 'PENDING',
        decidedBy: null, decidedAt: null, comment: null, active: true,
      },
    ],
    availableActions: ['APPROVE', 'REJECT'],
    editable: false,
    ...overrides,
  };
}
