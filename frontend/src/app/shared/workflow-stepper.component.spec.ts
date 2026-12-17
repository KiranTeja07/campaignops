import { ComponentFixture, TestBed } from '@angular/core/testing';

import { CampaignStatus } from '../core/models';
import { WorkflowStepperComponent } from './workflow-stepper.component';

describe('WorkflowStepperComponent', () => {
  let fixture: ComponentFixture<WorkflowStepperComponent>;

  function render(status: CampaignStatus, reached: CampaignStatus | null = null): { label: string; cls: string }[] {
    fixture = TestBed.createComponent(WorkflowStepperComponent);
    fixture.componentRef.setInput('status', status);
    fixture.componentRef.setInput('reached', reached);
    fixture.detectChanges();
    return Array.from(fixture.nativeElement.querySelectorAll('li') as NodeListOf<HTMLElement>).map((li) => ({
      label: li.querySelector('.step-label')!.textContent!.trim(),
      cls: li.className,
    }));
  }

  it('shows the five main stages with the current one highlighted', () => {
    const steps = render('APPROVED');
    expect(steps.map((s) => s.label)).toEqual(['Draft', 'Submitted', 'Approved', 'In progress', 'Completed']);
    expect(steps[1].cls).toContain('step-done');
    expect(steps[2].cls).toContain('step-current');
    expect(steps[3].cls).toContain('step-todo');
  });

  it('marks every stage done once completed', () => {
    expect(render('COMPLETED').every((s) => s.cls.includes('step-done'))).toBeTrue();
  });

  it('shows a rejection after submission', () => {
    const steps = render('REJECTED');
    expect(steps.map((s) => s.label)).toEqual(['Draft', 'Submitted', 'Rejected']);
    expect(steps[2].cls).toContain('step-rejected');
  });

  it('shows a cancellation where it happened', () => {
    const steps = render('CANCELLED', 'APPROVED');
    expect(steps.map((s) => s.label)).toEqual(['Draft', 'Submitted', 'Approved', 'Cancelled']);
    expect(steps[3].cls).toContain('step-cancelled');
  });
});
