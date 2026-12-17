import { Component, computed, input } from '@angular/core';

import { CampaignStatus } from '../core/models';

interface Step {
  label: string;
  state: 'done' | 'current' | 'todo' | 'rejected' | 'cancelled';
}

const MAIN: CampaignStatus[] = ['DRAFT', 'SUBMITTED', 'APPROVED', 'IN_PROGRESS', 'COMPLETED'];
const LABELS: Record<string, string> = {
  DRAFT: 'Draft',
  SUBMITTED: 'Submitted',
  APPROVED: 'Approved',
  IN_PROGRESS: 'In progress',
  COMPLETED: 'Completed',
};

/** Draft -> Submitted -> Approved -> In progress -> Completed, with rejection/cancellation shown in place. */
@Component({
  selector: 'app-workflow-stepper',
  template: `
    <ol class="stepper" aria-label="Workflow progress">
      @for (step of steps(); track step.label; let i = $index) {
        <li class="step step-{{ step.state }}" [attr.aria-current]="step.state === 'current' ? 'step' : null">
          <span class="step-dot">{{ step.state === 'done' ? '✓' : step.state === 'rejected' || step.state === 'cancelled' ? '✕' : i + 1 }}</span>
          <span class="step-label">{{ step.label }}</span>
        </li>
      }
    </ol>
  `,
})
export class WorkflowStepperComponent {
  readonly status = input.required<CampaignStatus>();
  /** Furthest main-line status reached before a rejection/cancellation. */
  readonly reached = input<CampaignStatus | null>(null);

  readonly steps = computed<Step[]>(() => {
    const status = this.status();
    if (status === 'REJECTED') {
      return MAIN.slice(0, 2).map<Step>((s) => ({ label: LABELS[s], state: 'done' }))
        .concat([{ label: 'Rejected', state: 'rejected' }]);
    }
    if (status === 'CANCELLED') {
      const reached = this.reached() ?? 'DRAFT';
      const upto = Math.max(0, MAIN.indexOf(reached));
      return MAIN.slice(0, upto + 1).map<Step>((s) => ({ label: LABELS[s], state: 'done' }))
        .concat([{ label: 'Cancelled', state: 'cancelled' }]);
    }
    const index = MAIN.indexOf(status);
    return MAIN.map((s, i) => ({
      label: LABELS[s],
      state: i < index || status === 'COMPLETED' ? 'done' : i === index ? 'current' : 'todo',
    }));
  });
}
