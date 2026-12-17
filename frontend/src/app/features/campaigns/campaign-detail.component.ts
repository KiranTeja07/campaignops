import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { catchError, forkJoin, of } from 'rxjs';

import { AdminService } from '../../core/admin.service';
import { toApiError } from '../../core/api-error';
import { CampaignService } from '../../core/campaign.service';
import {
  ApprovalTaskView,
  AuditEntry,
  CampaignDetail,
  CampaignStatus,
  FormField,
  WorkflowAction,
} from '../../core/models';
import { HumanizePipe } from '../../shared/humanize.pipe';
import { StatusBadgeComponent } from '../../shared/status-badge.component';
import { WorkflowStepperComponent } from '../../shared/workflow-stepper.component';

export const ACTION_LABELS: Record<WorkflowAction, string> = {
  SUBMIT: 'Submit for approval',
  APPROVE: 'Approve',
  REJECT: 'Reject',
  REOPEN: 'Reopen as draft',
  START: 'Start campaign',
  UPDATE_PROGRESS: 'Update progress',
  COMPLETE: 'Mark completed',
  CANCEL: 'Cancel campaign',
};

const ACTION_STYLE: Partial<Record<WorkflowAction, string>> = {
  APPROVE: 'btn-success',
  SUBMIT: 'btn-primary',
  START: 'btn-primary',
  COMPLETE: 'btn-success',
  REJECT: 'btn-danger',
  CANCEL: 'btn-danger-ghost',
};

interface ApprovalRound {
  round: number;
  tasks: ApprovalTaskView[];
}

@Component({
  selector: 'app-campaign-detail',
  imports: [ReactiveFormsModule, RouterLink, DatePipe, CurrencyPipe, HumanizePipe, StatusBadgeComponent, WorkflowStepperComponent],
  templateUrl: './campaign-detail.component.html',
})
export class CampaignDetailComponent {
  readonly id = input.required<string>();

  private readonly campaigns = inject(CampaignService);
  private readonly admin = inject(AdminService);
  private readonly fb = inject(FormBuilder);

  readonly campaign = signal<CampaignDetail | null>(null);
  readonly audit = signal<AuditEntry[]>([]);
  readonly fields = signal<FormField[]>([]);
  readonly loading = signal(true);
  readonly loadError = signal<string | null>(null);
  readonly pendingAction = signal<WorkflowAction | null>(null);
  readonly busy = signal(false);
  readonly actionError = signal<string | null>(null);
  readonly flash = signal<string | null>(null);

  readonly actionForm = this.fb.nonNullable.group({
    comment: ['', Validators.maxLength(2000)],
    progress: [0, [Validators.required, Validators.min(0), Validators.max(100)]],
  });

  readonly labels = ACTION_LABELS;

  /** For cancelled campaigns, the furthest main-line status reached, read from the audit trail. */
  readonly reached = computed<CampaignStatus | null>(() => {
    const cancelled = this.audit().find((e) => e.action === 'CANCELLED');
    return cancelled?.fromStatus ?? null;
  });

  readonly rounds = computed<ApprovalRound[]>(() => {
    const byRound = new Map<number, ApprovalTaskView[]>();
    for (const t of this.campaign()?.approvals ?? []) {
      byRound.set(t.round, [...(byRound.get(t.round) ?? []), t]);
    }
    return [...byRound.entries()]
      .sort(([a], [b]) => b - a)
      .map(([round, tasks]) => ({ round, tasks: tasks.sort((x, y) => x.stepOrder - y.stepOrder) }));
  });

  readonly formEntries = computed(() => {
    const c = this.campaign();
    if (!c) return [];
    const byKey = new Map(this.fields().map((f) => [f.key, f.label]));
    return Object.entries(c.formData).map(([key, value]) => ({
      label: byKey.get(key) ?? key,
      value: Array.isArray(value) ? value.join(', ') : typeof value === 'boolean' ? (value ? 'Yes' : 'No') : String(value),
    }));
  });

  constructor() {
    effect(() => {
      const id = Number(this.id());
      untracked(() => {
        this.pendingAction.set(null);
        this.flash.set(null);
        this.load(id);
      });
    });
  }

  load(id = Number(this.id())): void {
    this.loading.set(true);
    forkJoin({
      campaign: this.campaigns.get(id),
      audit: this.campaigns.audit(id),
      templates: this.admin.listTemplates().pipe(catchError(() => of([]))),
    }).subscribe({
      next: ({ campaign, audit, templates }) => {
        this.campaign.set(campaign);
        this.audit.set(audit);
        this.fields.set(templates.find((t) => t.code === campaign.typeCode)?.fields ?? []);
        this.loading.set(false);
      },
      error: (err) => {
        this.loading.set(false);
        this.loadError.set(toApiError(err).message);
      },
    });
  }

  actionClass(action: WorkflowAction): string {
    return ACTION_STYLE[action] ?? '';
  }

  choose(action: WorkflowAction): void {
    this.actionError.set(null);
    this.flash.set(null);
    this.pendingAction.set(action);
    const comment = this.actionForm.controls.comment;
    comment.setValidators(action === 'REJECT' ? [Validators.required, Validators.maxLength(2000)] : [Validators.maxLength(2000)]);
    this.actionForm.reset({ comment: '', progress: this.campaign()?.progress ?? 0 });
  }

  cancelAction(): void {
    this.pendingAction.set(null);
    this.actionError.set(null);
  }

  confirm(): void {
    const action = this.pendingAction();
    const campaign = this.campaign();
    if (!action || !campaign) return;
    this.actionForm.markAllAsTouched();
    if (this.actionForm.controls.comment.invalid || (action === 'UPDATE_PROGRESS' && this.actionForm.controls.progress.invalid)) {
      return;
    }
    const { comment, progress } = this.actionForm.getRawValue();
    this.busy.set(true);
    this.actionError.set(null);
    this.campaigns
      .transition(campaign.id, {
        action,
        comment: comment.trim() || null,
        progress: action === 'UPDATE_PROGRESS' ? progress : null,
      })
      .subscribe({
        next: (updated) => {
          this.busy.set(false);
          this.pendingAction.set(null);
          this.campaign.set(updated);
          this.flash.set(`${ACTION_LABELS[action]}: done. ${updated.reference} is now ${updated.status.toLowerCase().replace('_', ' ')}.`);
          this.campaigns.audit(updated.id).subscribe((a) => this.audit.set(a));
        },
        error: (err) => {
          this.busy.set(false);
          const apiError = toApiError(err);
          this.actionError.set(apiError.fieldErrors['comment'] ?? apiError.fieldErrors['progress'] ?? apiError.message);
          if (err?.status === 409) this.load();
        },
      });
  }

  detailsText(details: Record<string, unknown> | null): string {
    if (!details) return '';
    return Object.entries(details)
      .map(([k, v]) => `${k}: ${Array.isArray(v) ? v.join(', ') : typeof v === 'object' && v !== null ? JSON.stringify(v) : v}`)
      .join(' · ');
  }
}
