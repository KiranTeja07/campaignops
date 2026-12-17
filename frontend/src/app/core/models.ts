export type Role = 'REQUESTER' | 'APPROVER' | 'ADMIN';

export type CampaignStatus =
  | 'DRAFT'
  | 'SUBMITTED'
  | 'APPROVED'
  | 'IN_PROGRESS'
  | 'COMPLETED'
  | 'REJECTED'
  | 'CANCELLED';

export const CAMPAIGN_STATUSES: CampaignStatus[] = [
  'DRAFT', 'SUBMITTED', 'APPROVED', 'IN_PROGRESS', 'COMPLETED', 'REJECTED', 'CANCELLED',
];

export type Region = 'NA' | 'EU' | 'APAC' | 'LATAM' | 'MEA';
export const REGIONS: Region[] = ['NA', 'EU', 'APAC', 'LATAM', 'MEA'];

export type Priority = 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL';
export const PRIORITIES: Priority[] = ['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'];

export type WorkflowAction =
  | 'SUBMIT'
  | 'APPROVE'
  | 'REJECT'
  | 'REOPEN'
  | 'START'
  | 'UPDATE_PROGRESS'
  | 'COMPLETE'
  | 'CANCEL';

export type TaskStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'SKIPPED';

export interface UserView {
  id: number;
  username: string;
  displayName: string;
  email: string;
  roles: Role[];
  approverGroups: string[];
}

export interface LoginResponse {
  token: string;
  expiresAt: string;
  user: UserView;
}

export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface CampaignSummary {
  id: number;
  reference: string;
  title: string;
  typeCode: string;
  typeName: string;
  status: CampaignStatus;
  ownerUsername: string;
  ownerName: string;
  budget: number;
  region: Region;
  priority: Priority;
  startDate: string | null;
  endDate: string | null;
  progress: number;
  pendingApprovalGroups: string[];
  updatedAt: string;
}

export interface ApprovalTaskView {
  id: number;
  round: number;
  stepOrder: number;
  approverGroup: string;
  ruleName: string;
  status: TaskStatus;
  decidedBy: string | null;
  decidedAt: string | null;
  comment: string | null;
  active: boolean;
}

export interface CampaignDetail extends Omit<CampaignSummary, 'pendingApprovalGroups'> {
  description: string | null;
  formData: Record<string, unknown>;
  submissionRound: number;
  version: number;
  createdAt: string;
  submittedAt: string | null;
  approvedAt: string | null;
  completedAt: string | null;
  approvals: ApprovalTaskView[];
  availableActions: WorkflowAction[];
  editable: boolean;
}

export interface CampaignRequest {
  title: string;
  description: string | null;
  typeCode: string;
  budget: number;
  region: Region;
  priority: Priority;
  startDate: string | null;
  endDate: string | null;
  formData: Record<string, unknown>;
  version?: number;
}

export interface CampaignFilter {
  status?: CampaignStatus[];
  type?: string;
  region?: Region | '';
  owner?: string;
  q?: string;
  page?: number;
  size?: number;
  sort?: string;
  dir?: 'asc' | 'desc';
}

export interface TransitionRequest {
  action: WorkflowAction;
  comment?: string | null;
  progress?: number | null;
}

export interface AuditEntry {
  id: number;
  action: string;
  fromStatus: CampaignStatus | null;
  toStatus: CampaignStatus | null;
  actor: string;
  comment: string | null;
  details: Record<string, unknown> | null;
  occurredAt: string;
}

export interface InboxItem {
  taskId: number;
  campaignId: number;
  reference: string;
  title: string;
  typeCode: string;
  ownerName: string;
  budget: number;
  region: Region;
  priority: Priority;
  startDate: string | null;
  stepOrder: number;
  approverGroup: string;
  ruleName: string;
  submittedAt: string | null;
}

export interface DashboardSummary {
  byStatus: Record<CampaignStatus, number>;
  total: number;
  awaitingMyApproval: number;
  myActiveCampaigns: number;
}

export type FieldType = 'TEXT' | 'TEXTAREA' | 'NUMBER' | 'DATE' | 'EMAIL' | 'SELECT' | 'MULTISELECT' | 'CHECKBOX';
export const FIELD_TYPES: FieldType[] = ['TEXT', 'TEXTAREA', 'NUMBER', 'DATE', 'EMAIL', 'SELECT', 'MULTISELECT', 'CHECKBOX'];

export interface FormField {
  key: string;
  label: string;
  type: FieldType;
  required: boolean;
  options?: string[] | null;
  min?: number | null;
  max?: number | null;
  maxLength?: number | null;
  pattern?: string | null;
  placeholder?: string | null;
  helpText?: string | null;
}

export interface FormTemplate {
  id: number;
  code: string;
  name: string;
  description: string | null;
  fields: FormField[];
  active: boolean;
  version: number;
  updatedAt: string;
}

export interface FormTemplateRequest {
  code: string;
  name: string;
  description: string | null;
  fields: FormField[];
  active: boolean;
}

export interface ApprovalRule {
  id: number;
  name: string;
  description: string | null;
  stepOrder: number;
  approverGroup: string;
  campaignTypes: string[];
  regions: Region[];
  priorities: Priority[];
  minBudget: number | null;
  maxBudget: number | null;
  active: boolean;
  updatedAt: string;
}

export type ApprovalRuleRequest = Omit<ApprovalRule, 'id' | 'updatedAt'>;

export interface RouteStep {
  stepOrder: number;
  approverGroup: string;
  ruleName: string;
}

export interface NotificationView {
  id: number;
  campaignId: number | null;
  type: string;
  title: string;
  message: string;
  read: boolean;
  createdAt: string;
}

export interface FieldViolation {
  field: string;
  message: string;
}

export interface ProblemDetail {
  title?: string;
  detail?: string;
  status?: number;
  errors?: FieldViolation[];
}
