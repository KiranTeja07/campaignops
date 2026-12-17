import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, TestRequest, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed, fakeAsync, tick } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { ALICE, EMAIL_TEMPLATE, page, signIn, signOut, summary } from '../../../testing/fixtures';
import { DashboardSummary } from '../../core/models';
import { CampaignListComponent } from './campaign-list.component';

const DASHBOARD: DashboardSummary = {
  byStatus: { DRAFT: 1, SUBMITTED: 2, APPROVED: 1, IN_PROGRESS: 1, COMPLETED: 3, REJECTED: 0, CANCELLED: 1 },
  total: 9,
  awaitingMyApproval: 0,
  myActiveCampaigns: 2,
};

describe('CampaignListComponent', () => {
  let fixture: ComponentFixture<CampaignListComponent>;
  let http: HttpTestingController;

  function expectSearch(): TestRequest {
    return http.expectOne((r) => r.url === '/api/campaigns');
  }

  /** Must run inside fakeAsync: the component starts its debounce timers in the constructor. */
  function init(): void {
    fixture = TestBed.createComponent(CampaignListComponent);
    fixture.detectChanges();
    http.expectOne('/api/form-templates').flush([EMAIL_TEMPLATE]);
    http.expectOne('/api/dashboard/summary').flush(DASHBOARD);
    tick(300);
    fixture.detectChanges();
  }

  beforeEach(() => {
    signIn(ALICE);
    TestBed.configureTestingModule({
      imports: [CampaignListComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    signOut();
  });

  it('renders campaigns with status, owner and progress', fakeAsync(() => {
    init();
    const req = expectSearch();
    expect(req.request.params.get('page')).toBe('0');
    expect(req.request.params.get('sort')).toBe('updatedAt');
    req.flush(page([summary(), summary({ id: 2, reference: 'CMP-00002', title: 'Webinar', status: 'IN_PROGRESS', progress: 45, pendingApprovalGroups: [] })]));
    fixture.detectChanges();

    const rows = fixture.nativeElement.querySelectorAll('[data-testid=campaign-table] tbody tr') as NodeListOf<HTMLElement>;
    expect(rows.length).toBe(2);
    expect(rows[0].textContent).toContain('CMP-00001');
    expect(rows[0].textContent).toContain('Submitted');
    expect(rows[0].textContent).toContain('Waiting on FINANCE');
    expect(rows[1].textContent).toContain('In progress');
    expect(rows[1].textContent).toContain('45%');
    expect(fixture.nativeElement.querySelector('.stat-value').textContent.trim()).toBe('9');
  }));

  it('debounces the search box into a single request', fakeAsync(() => {
    init();
    expectSearch().flush(page([summary()]));

    const input = fixture.nativeElement.querySelector('[data-testid=search]') as HTMLInputElement;
    for (const value of ['p', 'pr', 'pro', 'promo']) {
      input.value = value;
      input.dispatchEvent(new Event('input'));
      tick(50);
    }
    http.expectNone((r) => r.url === '/api/campaigns');
    tick(300);

    const req = expectSearch();
    expect(req.request.params.get('q')).toBe('promo');
    req.flush(page([]));
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No campaigns match these filters.');
  }));

  it('filters by status from the summary cards and restricts to my campaigns', fakeAsync(() => {
    init();
    expectSearch().flush(page([summary()]));

    (fixture.nativeElement.querySelectorAll('.stat')[1] as HTMLButtonElement).click();
    tick(300);
    expect(expectSearch().request.params.getAll('status')).toEqual(['SUBMITTED']);

    fixture.componentInstance.filters.patchValue({ mine: true });
    tick(300);
    const req = expectSearch();
    expect(req.request.params.get('owner')).toBe('alice');
    req.flush(page([]));
  }));

  it('pages and sorts', fakeAsync(() => {
    init();
    expectSearch().flush(page([summary()], { totalPages: 3, totalElements: 25 }));
    fixture.detectChanges();

    const next = Array.from(fixture.nativeElement.querySelectorAll('.pager button') as NodeListOf<HTMLButtonElement>).find((b) =>
      b.textContent!.includes('Next'),
    )!;
    next.click();
    tick(10);
    const pageReq = expectSearch();
    expect(pageReq.request.params.get('page')).toBe('1');
    pageReq.flush(page([summary()], { page: 1, totalPages: 3, totalElements: 25 }));

    fixture.componentInstance.sortBy('budget');
    tick(10);
    const sortReq = expectSearch();
    expect(sortReq.request.params.get('sort')).toBe('budget');
    expect(sortReq.request.params.get('dir')).toBe('asc');
    sortReq.flush(page([]));
  }));
});
