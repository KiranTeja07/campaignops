import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import {
  AuditEntry,
  CampaignDetail,
  CampaignFilter,
  CampaignRequest,
  CampaignSummary,
  DashboardSummary,
  InboxItem,
  Page,
  TransitionRequest,
} from './models';

@Injectable({ providedIn: 'root' })
export class CampaignService {
  private readonly http = inject(HttpClient);

  search(filter: CampaignFilter): Observable<Page<CampaignSummary>> {
    let params = new HttpParams();
    (filter.status ?? []).forEach((s) => (params = params.append('status', s)));
    const scalar: Record<string, string | number | undefined> = {
      type: filter.type,
      region: filter.region,
      owner: filter.owner,
      q: filter.q?.trim(),
      page: filter.page,
      size: filter.size,
      sort: filter.sort,
      dir: filter.dir,
    };
    Object.entries(scalar).forEach(([key, value]) => {
      if (value !== undefined && value !== null && value !== '') {
        params = params.set(key, String(value));
      }
    });
    return this.http.get<Page<CampaignSummary>>('/api/campaigns', { params });
  }

  get(id: number): Observable<CampaignDetail> {
    return this.http.get<CampaignDetail>(`/api/campaigns/${id}`);
  }

  create(request: CampaignRequest): Observable<CampaignDetail> {
    return this.http.post<CampaignDetail>('/api/campaigns', request);
  }

  update(id: number, request: CampaignRequest): Observable<CampaignDetail> {
    return this.http.put<CampaignDetail>(`/api/campaigns/${id}`, request);
  }

  transition(id: number, request: TransitionRequest): Observable<CampaignDetail> {
    return this.http.post<CampaignDetail>(`/api/campaigns/${id}/transitions`, request);
  }

  audit(id: number): Observable<AuditEntry[]> {
    return this.http.get<AuditEntry[]>(`/api/campaigns/${id}/audit`);
  }

  inbox(): Observable<InboxItem[]> {
    return this.http.get<InboxItem[]>('/api/approvals/inbox');
  }

  dashboard(): Observable<DashboardSummary> {
    return this.http.get<DashboardSummary>('/api/dashboard/summary');
  }
}
