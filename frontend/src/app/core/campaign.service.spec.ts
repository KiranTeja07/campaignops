import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { detail, page, summary } from '../../testing/fixtures';
import { toApiError } from './api-error';
import { CampaignService } from './campaign.service';

describe('CampaignService', () => {
  let service: CampaignService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(CampaignService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('serialises filters as query params, repeating status and skipping blanks', () => {
    service
      .search({ status: ['SUBMITTED', 'APPROVED'], type: 'EMAIL', region: '', q: '  promo ', page: 2, size: 10, sort: 'budget', dir: 'asc' })
      .subscribe((result) => expect(result.content.length).toBe(1));

    const req = http.expectOne((r) => r.url === '/api/campaigns');
    expect(req.request.params.getAll('status')).toEqual(['SUBMITTED', 'APPROVED']);
    expect(req.request.params.get('type')).toBe('EMAIL');
    expect(req.request.params.has('region')).toBeFalse();
    expect(req.request.params.get('q')).toBe('promo');
    expect(req.request.params.get('page')).toBe('2');
    expect(req.request.params.get('sort')).toBe('budget');
    expect(req.request.params.get('dir')).toBe('asc');
    req.flush(page([summary()]));
  });

  it('posts workflow transitions', () => {
    service.transition(7, { action: 'REJECT', comment: 'Too expensive' }).subscribe((c) => expect(c.status).toBe('REJECTED'));
    const req = http.expectOne('/api/campaigns/7/transitions');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ action: 'REJECT', comment: 'Too expensive' });
    req.flush(detail({ id: 7, status: 'REJECTED' }));
  });

  it('sends the version on update for optimistic locking', () => {
    service
      .update(3, {
        title: 'T', description: null, typeCode: 'EMAIL', budget: 100, region: 'NA', priority: 'LOW',
        startDate: null, endDate: null, formData: {}, version: 4,
      })
      .subscribe();
    const req = http.expectOne('/api/campaigns/3');
    expect(req.request.method).toBe('PUT');
    expect(req.request.body.version).toBe(4);
    req.flush(detail());
  });

  it('turns problem details into field errors', () => {
    let error: unknown;
    service.create({} as never).subscribe({ error: (e) => (error = e) });
    http.expectOne('/api/campaigns').flush(
      { title: 'Validation failed', detail: 'Campaign is not ready', errors: [{ field: 'formData.subjectLine', message: 'Subject line is required' }] },
      { status: 400, statusText: 'Bad Request' },
    );
    const apiError = toApiError(error);
    expect(apiError.message).toBe('Campaign is not ready');
    expect(apiError.fieldErrors).toEqual({ 'formData.subjectLine': 'Subject line is required' });
  });

  it('explains when the server cannot be reached', () => {
    expect(toApiError(new HttpErrorResponse({ status: 0 })).message).toContain('Cannot reach the server');
  });
});
