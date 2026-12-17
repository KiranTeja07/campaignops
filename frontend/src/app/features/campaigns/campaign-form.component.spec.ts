import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed, fakeAsync, tick } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';

import { ALICE, EMAIL_TEMPLATE, detail, signIn, signOut } from '../../../testing/fixtures';
import { FormTemplate } from '../../core/models';
import { CampaignFormComponent } from './campaign-form.component';

const EVENT_TEMPLATE: FormTemplate = {
  ...EMAIL_TEMPLATE,
  id: 2,
  code: 'EVENT',
  name: 'Event',
  fields: [{ key: 'venue', label: 'Venue', type: 'TEXT', required: true }],
};

describe('CampaignFormComponent', () => {
  let fixture: ComponentFixture<CampaignFormComponent>;
  let component: CampaignFormComponent;
  let http: HttpTestingController;

  function q<T extends HTMLElement>(selector: string): T {
    return fixture.nativeElement.querySelector(selector) as T;
  }

  function init(): void {
    fixture.detectChanges();
    http.expectOne('/api/form-templates').flush([EMAIL_TEMPLATE, EVENT_TEMPLATE]);
    fixture.detectChanges();
  }

  function fillValid(): void {
    component.form.patchValue({ title: 'Summer sale', budget: 20000, region: 'NA', priority: 'LOW', startDate: '2026-06-01', endDate: '2026-06-30' });
    component.details.patchValue({ audienceSegment: 'LOYAL', subjectLine: 'Hello', sendVolume: 5000 });
  }

  beforeEach(() => {
    signIn(ALICE);
    TestBed.configureTestingModule({
      imports: [CampaignFormComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    fixture = TestBed.createComponent(CampaignFormComponent);
    component = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    signOut();
  });

  it('builds the dynamic fields from the selected campaign type', () => {
    init();
    expect(q('[data-testid=field-audienceSegment]')).toBeTruthy();
    expect(q('[data-testid=field-sendVolume]')).toBeTruthy();

    component.form.controls.typeCode.setValue('EVENT');
    fixture.detectChanges();
    expect(q('[data-testid=field-sendVolume]')).toBeNull();
    expect(component.details.contains('venue')).toBeTrue();
  });

  it('previews the approval route as inputs change', fakeAsync(() => {
    init();
    component.form.patchValue({ budget: 80000, region: 'EU' });
    tick(300);

    const req = http.expectOne('/api/approval-rules/preview');
    expect(req.request.body).toEqual({ typeCode: 'EMAIL', budget: 80000, region: 'EU', priority: 'MEDIUM' });
    req.flush({
      steps: [
        { stepOrder: 1, approverGroup: 'MARKETING', ruleName: 'All campaigns' },
        { stepOrder: 2, approverGroup: 'FINANCE', ruleName: 'Budget over 50k' },
        { stepOrder: 2, approverGroup: 'LEGAL', ruleName: 'EU region' },
      ],
    });
    fixture.detectChanges();

    const steps = fixture.nativeElement.querySelectorAll('[data-testid=route-preview] > li');
    expect(steps.length).toBe(2);
    expect(steps[1].textContent).toContain('FINANCE');
    expect(steps[1].textContent).toContain('LEGAL');
    expect(steps[1].textContent).toContain('Parallel');
  }));

  it('blocks submission while required details are missing but allows a partial draft', fakeAsync(() => {
    init();
    component.form.patchValue({ title: 'Draft idea', budget: 1000 });
    tick(300);
    http.expectOne('/api/approval-rules/preview').flush({ steps: [] });

    component.submit();
    fixture.detectChanges();
    http.expectNone('/api/campaigns');
    expect(fixture.nativeElement.textContent).toContain('Audience segment is required');

    const router = TestBed.inject(Router);
    const navigate = spyOn(router, 'navigate').and.resolveTo(true);
    component.saveDraft();
    const req = http.expectOne('/api/campaigns');
    expect(req.request.method).toBe('POST');
    expect(req.request.body.formData).toEqual({ abTest: false });
    req.flush(detail({ id: 42, status: 'DRAFT' }));
    expect(navigate).toHaveBeenCalledWith(['/campaigns', 42]);
  }));

  it('creates then submits, and shows server field errors on the right inputs', fakeAsync(() => {
    const navigate = spyOn(TestBed.inject(Router), 'navigate').and.resolveTo(true);
    init();
    fillValid();
    tick(300);
    http.expectOne('/api/approval-rules/preview').flush({ steps: [] });

    component.submit();
    http.expectOne('/api/campaigns').flush(detail({ id: 42, status: 'DRAFT', version: 0 }));
    const submit = http.expectOne('/api/campaigns/42/transitions');
    expect(submit.request.body).toEqual({ action: 'SUBMIT' });
    submit.flush(
      { title: 'Validation failed', detail: 'Campaign is not ready for submission', errors: [{ field: 'formData.subjectLine', message: 'Subject line is blocked' }] },
      { status: 400, statusText: 'Bad Request' },
    );
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Subject line is blocked');
    expect(component.existing()?.id).toBe(42);

    // The draft now exists, so a retry updates it instead of creating a duplicate.
    component.details.controls['subjectLine'].setValue('Better subject');
    component.submit();
    const update = http.expectOne('/api/campaigns/42');
    expect(update.request.method).toBe('PUT');
    expect(update.request.body.version).toBe(0);
    update.flush(detail({ id: 42, status: 'DRAFT', version: 1 }));
    http.expectOne('/api/campaigns/42/transitions').flush(detail({ id: 42 }));
    expect(navigate).toHaveBeenCalledWith(['/campaigns', 42]);
  }));

  it('rejects an end date before the start date', () => {
    init();
    component.form.patchValue({ startDate: '2026-06-30', endDate: '2026-06-01' });
    fixture.detectChanges();
    expect(component.form.hasError('dateRange')).toBeTrue();
    expect(fixture.nativeElement.textContent).toContain('End date must be on or after the start date');
  });
});
