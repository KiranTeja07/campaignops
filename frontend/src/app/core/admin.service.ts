import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';

import {
  ApprovalRule,
  ApprovalRuleRequest,
  FormTemplate,
  FormTemplateRequest,
  Priority,
  Region,
  RouteStep,
} from './models';

@Injectable({ providedIn: 'root' })
export class AdminService {
  private readonly http = inject(HttpClient);

  activeTemplates(): Observable<FormTemplate[]> {
    return this.listTemplates().pipe(map((list) => list.filter((t) => t.active)));
  }

  listTemplates(): Observable<FormTemplate[]> {
    return this.http.get<FormTemplate[]>('/api/form-templates');
  }

  createTemplate(request: FormTemplateRequest): Observable<FormTemplate> {
    return this.http.post<FormTemplate>('/api/form-templates', request);
  }

  updateTemplate(code: string, request: FormTemplateRequest): Observable<FormTemplate> {
    return this.http.put<FormTemplate>(`/api/form-templates/${code}`, request);
  }

  listRules(): Observable<ApprovalRule[]> {
    return this.http.get<ApprovalRule[]>('/api/approval-rules');
  }

  createRule(request: ApprovalRuleRequest): Observable<ApprovalRule> {
    return this.http.post<ApprovalRule>('/api/approval-rules', request);
  }

  updateRule(id: number, request: ApprovalRuleRequest): Observable<ApprovalRule> {
    return this.http.put<ApprovalRule>(`/api/approval-rules/${id}`, request);
  }

  deleteRule(id: number): Observable<void> {
    return this.http.delete<void>(`/api/approval-rules/${id}`);
  }

  previewRouting(input: { typeCode: string; budget: number; region: Region; priority: Priority }): Observable<RouteStep[]> {
    return this.http.post<{ steps: RouteStep[] }>('/api/approval-rules/preview', input).pipe(map((r) => r.steps));
  }

  approverGroups(): Observable<string[]> {
    return this.http.get<string[]>('/api/users/approver-groups');
  }
}
