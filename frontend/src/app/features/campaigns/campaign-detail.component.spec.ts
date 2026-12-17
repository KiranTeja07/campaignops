import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { CAROL, EMAIL_TEMPLATE, detail, signIn, signOut } from '../../../testing/fixtures';
import { AuditEntry } from '../../core/models';
import { CampaignDetailComponent } from './campaign-detail.component';

const AUDIT: AuditEntry[] = [
  { id: 1, action: 'CREATED', fromStatus: null, toStatus: 'DRAFT', actor: 'alice', comment: null, details: null, occurredAt: '2026-01-15T09:00:00Z' },
  { id: 2, action: 'SUBMITTED', fromStatus: 'DRAFT', toStatus: 'SUBMITTED', actor: 'alice', comment: null, details: { groups: ['MARKETING', 'FINANCE'] }, occurredAt: '2026-01-16T09:00:00Z' },
];

describe('CampaignDetailComponent', () => {
  let fixture: ComponentFixture<CampaignDetailComponent>;
  let http: HttpTestingController;

  function q<T extends HTMLElement>(selector: string): T {
    return fixture.nativeElement.querySelector(selector) as T;
  }

  function load(): void {
    fixture.componentRef.setInput('id', '1');
    fixture.detectChanges();
    http.expectOne('/api/campaigns/1').flush(detail());
    http.expectOne('/api/campaigns/1/audit').flush(AUDIT);
    http.expectOne('/api/form-templates').flush([EMAIL_TEMPLATE]);
    fixture.detectChanges();
  }

  beforeEach(() => {
    signIn(CAROL);
    TestBed.configureTestingModule({
      imports: [CampaignDetailComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    fixture = TestBed.createComponent(CampaignDetailComponent);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    signOut();
  });

  it('shows the campaign, its approvals, form data with labels and the audit trail', () => {
    load();
    expect(q('[data-testid=campaign-title]').textContent).toContain('Spring Loyalty Email');
    expect(fixture.nativeElement.textContent).toContain('Subject line');
    expect(fixture.nativeElement.textContent).toContain('We miss you');
    expect(fixture.nativeElement.textContent).toContain('Looks good');
    expect(q('.step-current').textContent).toContain('Submitted');
    const audit = fixture.nativeElement.querySelectorAll('[data-testid=audit] li');
    expect(audit.length).toBe(2);
    expect(audit[1].textContent).toContain('Draft → Submitted');
  });

  it('offers only the actions the server allows', () => {
    load();
    const buttons = Array.from(fixture.nativeElement.querySelectorAll('[data-testid=actions] button') as NodeListOf<HTMLElement>);
    expect(buttons.map((b) => b.textContent!.trim())).toEqual(['Approve', 'Reject']);
  });

  it('requires a comment before rejecting', () => {
    load();
    q<HTMLButtonElement>('[data-testid=action-REJECT]').click();
    fixture.detectChanges();
    q<HTMLButtonElement>('[data-testid=confirm]').click();
    fixture.detectChanges();

    http.expectNone('/api/campaigns/1/transitions');
    expect(fixture.nativeElement.textContent).toContain('A comment is required when rejecting');

    const comment = q<HTMLTextAreaElement>('[data-testid=comment]');
    comment.value = 'Budget too high';
    comment.dispatchEvent(new Event('input'));
    q<HTMLButtonElement>('[data-testid=confirm]').click();

    const req = http.expectOne('/api/campaigns/1/transitions');
    expect(req.request.body).toEqual({ action: 'REJECT', comment: 'Budget too high', progress: null });
    req.flush(detail({ status: 'REJECTED', availableActions: [] }));
    http.expectOne('/api/campaigns/1/audit').flush(AUDIT);
    fixture.detectChanges();

    expect(q('[role=status]').textContent).toContain('is now rejected');
    expect(fixture.nativeElement.textContent).toContain('Nothing for you to do here right now.');
  });

  it('shows the reason when the server refuses an action', () => {
    load();
    q<HTMLButtonElement>('[data-testid=action-APPROVE]').click();
    fixture.detectChanges();
    q<HTMLButtonElement>('[data-testid=confirm]').click();
    http
      .expectOne('/api/campaigns/1/transitions')
      .flush({ title: 'Forbidden', detail: 'You cannot approve or reject your own campaign' }, { status: 403, statusText: 'Forbidden' });
    fixture.detectChanges();
    expect(q('[data-testid=actions] [role=alert]').textContent).toContain('You cannot approve or reject your own campaign');
  });
});
