import { Component, inject, signal } from '@angular/core';
import { AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, ValidatorFn, Validators } from '@angular/forms';

import { AdminService } from '../../core/admin.service';
import { toApiError } from '../../core/api-error';
import {
  ApprovalRule,
  ApprovalRuleRequest,
  FormTemplate,
  PRIORITIES,
  Priority,
  REGIONS,
  Region,
  RouteStep,
} from '../../core/models';
import { HumanizePipe } from '../../shared/humanize.pipe';

export const budgetRangeValidator: ValidatorFn = (group: AbstractControl): ValidationErrors | null => {
  const min = group.get('minBudget')?.value;
  const max = group.get('maxBudget')?.value;
  return min != null && max != null && min !== '' && max !== '' && Number(max) <= Number(min) ? { budgetRange: true } : null;
};

@Component({
  selector: 'app-approval-rules',
  imports: [ReactiveFormsModule, HumanizePipe],
  templateUrl: './approval-rules.component.html',
})
export class ApprovalRulesComponent {
  private readonly admin = inject(AdminService);
  private readonly fb = inject(FormBuilder);

  readonly regions = REGIONS;
  readonly priorities = PRIORITIES;

  readonly rules = signal<ApprovalRule[]>([]);
  readonly templates = signal<FormTemplate[]>([]);
  readonly groups = signal<string[]>([]);
  readonly editingId = signal<number | null>(null);
  readonly showForm = signal(false);
  readonly error = signal<string | null>(null);
  readonly saving = signal(false);
  readonly preview = signal<RouteStep[] | null>(null);
  readonly previewError = signal<string | null>(null);

  readonly form = this.fb.group(
    {
      name: ['', [Validators.required, Validators.maxLength(120)]],
      description: ['', Validators.maxLength(500)],
      stepOrder: [1, [Validators.required, Validators.min(1), Validators.max(10)]],
      approverGroup: ['', [Validators.required, Validators.pattern(/^[A-Z][A-Z0-9_]{1,39}$/)]],
      campaignTypes: [[] as string[]],
      regions: [[] as Region[]],
      priorities: [[] as Priority[]],
      minBudget: [null as number | null, Validators.min(0)],
      maxBudget: [null as number | null, Validators.min(0)],
      active: [true],
    },
    { validators: budgetRangeValidator },
  );

  readonly previewForm = this.fb.nonNullable.group({
    typeCode: ['EMAIL', Validators.required],
    budget: [75000, [Validators.required, Validators.min(0)]],
    region: ['EU' as Region],
    priority: ['HIGH' as Priority],
  });

  constructor() {
    this.reload();
    this.admin.listTemplates().subscribe((t) => this.templates.set(t));
    this.admin.approverGroups().subscribe({ next: (g) => this.groups.set(g), error: () => this.groups.set([]) });
  }

  reload(): void {
    this.admin.listRules().subscribe({
      next: (rules) => this.rules.set(rules),
      error: (err) => this.error.set(toApiError(err).message),
    });
  }

  conditions(rule: ApprovalRule): string[] {
    const parts: string[] = [];
    if (rule.campaignTypes.length) parts.push(`type ∈ ${rule.campaignTypes.join(', ')}`);
    if (rule.regions.length) parts.push(`region ∈ ${rule.regions.join(', ')}`);
    if (rule.priorities.length) parts.push(`priority ∈ ${rule.priorities.join(', ')}`);
    if (rule.minBudget != null) parts.push(`budget ≥ ${rule.minBudget.toLocaleString()}`);
    if (rule.maxBudget != null) parts.push(`budget < ${rule.maxBudget.toLocaleString()}`);
    return parts.length ? parts : ['every campaign'];
  }

  newRule(): void {
    this.editingId.set(null);
    this.error.set(null);
    this.form.reset({ stepOrder: 1, campaignTypes: [], regions: [], priorities: [], active: true, name: '', description: '', approverGroup: '' });
    this.showForm.set(true);
  }

  edit(rule: ApprovalRule): void {
    this.editingId.set(rule.id);
    this.error.set(null);
    this.form.reset({
      name: rule.name,
      description: rule.description ?? '',
      stepOrder: rule.stepOrder,
      approverGroup: rule.approverGroup,
      campaignTypes: [...rule.campaignTypes],
      regions: [...rule.regions],
      priorities: [...rule.priorities],
      minBudget: rule.minBudget,
      maxBudget: rule.maxBudget,
      active: rule.active,
    });
    this.showForm.set(true);
  }

  close(): void {
    this.showForm.set(false);
  }

  toggle(controlName: 'campaignTypes' | 'regions' | 'priorities', value: string, checked: boolean): void {
    const control = this.form.controls[controlName];
    const current = (control.value ?? []) as string[];
    control.setValue((checked ? [...current, value] : current.filter((v) => v !== value)) as never);
  }

  has(controlName: 'campaignTypes' | 'regions' | 'priorities', value: string): boolean {
    return ((this.form.controls[controlName].value ?? []) as string[]).includes(value);
  }

  save(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid) return;
    const v = this.form.getRawValue();
    const request: ApprovalRuleRequest = {
      name: v.name!.trim(),
      description: v.description?.trim() || null,
      stepOrder: Number(v.stepOrder),
      approverGroup: v.approverGroup!.trim(),
      campaignTypes: v.campaignTypes ?? [],
      regions: v.regions ?? [],
      priorities: v.priorities ?? [],
      minBudget: v.minBudget === null || (v.minBudget as unknown) === '' ? null : Number(v.minBudget),
      maxBudget: v.maxBudget === null || (v.maxBudget as unknown) === '' ? null : Number(v.maxBudget),
      active: !!v.active,
    };
    const id = this.editingId();
    this.saving.set(true);
    (id ? this.admin.updateRule(id, request) : this.admin.createRule(request)).subscribe({
      next: () => {
        this.saving.set(false);
        this.showForm.set(false);
        this.reload();
        this.runPreview();
      },
      error: (err) => {
        this.saving.set(false);
        const e = toApiError(err);
        this.error.set([e.message, ...Object.values(e.fieldErrors)].join(' — '));
      },
    });
  }

  remove(rule: ApprovalRule): void {
    if (!confirm(`Delete rule "${rule.name}"? Campaigns already routed keep their approvers.`)) return;
    this.admin.deleteRule(rule.id).subscribe({
      next: () => {
        this.reload();
        this.runPreview();
      },
      error: (err) => this.error.set(toApiError(err).message),
    });
  }

  runPreview(): void {
    if (this.previewForm.invalid) return;
    const v = this.previewForm.getRawValue();
    this.previewError.set(null);
    this.admin.previewRouting({ ...v, budget: Number(v.budget) }).subscribe({
      next: (steps) => this.preview.set(steps),
      error: (err) => this.previewError.set(toApiError(err).message),
    });
  }
}
