import { Component, DestroyRef, OnInit, computed, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import {
  AbstractControl,
  FormBuilder,
  FormGroup,
  ReactiveFormsModule,
  ValidationErrors,
  ValidatorFn,
  Validators,
} from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Observable, catchError, debounceTime, distinctUntilChanged, filter, map, of, switchMap, tap } from 'rxjs';

import { AdminService } from '../../core/admin.service';
import { toApiError } from '../../core/api-error';
import { CampaignService } from '../../core/campaign.service';
import { DynamicFormService } from '../../core/dynamic-form.service';
import {
  CampaignDetail,
  CampaignRequest,
  FormField,
  FormTemplate,
  PRIORITIES,
  Priority,
  REGIONS,
  Region,
  RouteStep,
} from '../../core/models';
import { HumanizePipe } from '../../shared/humanize.pipe';

export const dateRangeValidator: ValidatorFn = (group: AbstractControl): ValidationErrors | null => {
  const start = group.get('startDate')?.value;
  const end = group.get('endDate')?.value;
  return start && end && end < start ? { dateRange: true } : null;
};

interface StepGroup {
  stepOrder: number;
  steps: RouteStep[];
}

const CORE_FIELDS = ['title', 'description', 'typeCode', 'budget', 'region', 'priority', 'startDate', 'endDate'];

@Component({
  selector: 'app-campaign-form',
  imports: [ReactiveFormsModule, RouterLink, HumanizePipe],
  templateUrl: './campaign-form.component.html',
})
export class CampaignFormComponent implements OnInit {
  /** Route param; absent when creating. */
  readonly id = input<string>();

  private readonly fb = inject(FormBuilder);
  private readonly campaigns = inject(CampaignService);
  private readonly admin = inject(AdminService);
  private readonly dynamicForms = inject(DynamicFormService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly regions = REGIONS;
  readonly priorities = PRIORITIES;

  readonly templates = signal<FormTemplate[]>([]);
  readonly fields = signal<FormField[]>([]);
  readonly templateName = signal('');
  readonly route = signal<RouteStep[] | null>(null);
  readonly existing = signal<CampaignDetail | null>(null);
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);
  readonly unmappedErrors = signal<string[]>([]);
  readonly loadError = signal<string | null>(null);

  readonly isEdit = computed(() => !!this.id());
  readonly routeGroups = computed<StepGroup[]>(() => {
    const groups = new Map<number, RouteStep[]>();
    for (const step of this.route() ?? []) {
      groups.set(step.stepOrder, [...(groups.get(step.stepOrder) ?? []), step]);
    }
    return [...groups.entries()].map(([stepOrder, steps]) => ({ stepOrder, steps }));
  });

  readonly form = this.fb.group(
    {
      title: ['', [Validators.required, Validators.maxLength(150)]],
      description: ['', Validators.maxLength(4000)],
      typeCode: ['', Validators.required],
      budget: [null as number | null, [Validators.required, Validators.min(0), Validators.max(999_999_999_999.99)]],
      region: ['NA' as Region, Validators.required],
      priority: ['MEDIUM' as Priority, Validators.required],
      startDate: [''],
      endDate: [''],
      details: this.fb.group({}) as FormGroup,
    },
    { validators: dateRangeValidator },
  );

  get details(): FormGroup {
    return this.form.controls.details as FormGroup;
  }

  ngOnInit(): void {
    this.admin.activeTemplates().subscribe({
      next: (templates) => {
        this.templates.set(templates);
        const id = this.id();
        if (id) {
          this.loadExisting(Number(id));
        } else if (templates.length) {
          this.form.controls.typeCode.setValue(templates[0].code);
        }
      },
      error: (err) => this.loadError.set(toApiError(err).message),
    });

    this.form.controls.typeCode.valueChanges
      .pipe(distinctUntilChanged(), takeUntilDestroyed(this.destroyRef))
      .subscribe((code) => this.applyTemplate(code ?? ''));

    this.form.valueChanges
      .pipe(
        map(() => this.form.getRawValue()),
        map((v) => ({ typeCode: v.typeCode ?? '', budget: v.budget, region: v.region, priority: v.priority })),
        distinctUntilChanged((a, b) => JSON.stringify(a) === JSON.stringify(b)),
        debounceTime(300),
        filter((v) => !!v.typeCode && v.budget !== null && v.budget >= 0),
        switchMap((v) =>
          this.admin
            .previewRouting({ typeCode: v.typeCode, budget: Number(v.budget), region: v.region!, priority: v.priority! })
            .pipe(catchError(() => of(null))),
        ),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((steps) => this.route.set(steps));
  }

  fieldError(field: FormField): string | null {
    const control = this.details.get(field.key);
    if (!control || !(control.touched || control.dirty)) return null;
    return this.dynamicForms.errorMessage(field, control.errors);
  }

  coreError(name: string, label: string): string | null {
    const control = this.form.get(name);
    if (!control || !control.touched || !control.errors) return null;
    const e = control.errors;
    if (e['required']) return `${label} is required`;
    if (e['maxlength']) return `${label} is too long`;
    if (e['min']) return `${label} cannot be negative`;
    if (e['max']) return `${label} is too large`;
    if (e['server']) return e['server'];
    return `${label} is invalid`;
  }

  toggleOption(key: string, option: string, checked: boolean): void {
    const control = this.details.get(key)!;
    const current: string[] = control.value ?? [];
    control.setValue(checked ? [...current, option] : current.filter((o) => o !== option));
    control.markAsTouched();
  }

  isSelected(key: string, option: string): boolean {
    return ((this.details.get(key)?.value as string[]) ?? []).includes(option);
  }

  /** Drafts may be incomplete, but whatever is filled in must already be well-formed. */
  canSaveDraft(): boolean {
    const core = ['title', 'typeCode', 'budget', 'region', 'priority', 'description'].every((n) => this.form.get(n)!.valid);
    const details = Object.values(this.details.controls).every((c) => {
      const errors = { ...(c.errors ?? {}) };
      delete errors['required'];
      return Object.keys(errors).length === 0;
    });
    return core && details && !this.form.hasError('dateRange');
  }

  saveDraft(): void {
    this.form.markAllAsTouched();
    if (!this.canSaveDraft()) {
      this.error.set('Fix the highlighted fields before saving.');
      return;
    }
    this.persist(false);
  }

  submit(): void {
    this.form.markAllAsTouched();
    const v = this.form.getRawValue();
    const missingDates = !v.startDate || !v.endDate;
    if (this.form.invalid || missingDates) {
      if (missingDates) {
        if (!v.startDate) this.form.controls.startDate.setErrors({ required: true });
        if (!v.endDate) this.form.controls.endDate.setErrors({ required: true });
      }
      this.error.set('Complete all required fields before submitting for approval.');
      return;
    }
    this.persist(true);
  }

  private persist(submit: boolean): void {
    this.saving.set(true);
    this.error.set(null);
    this.unmappedErrors.set([]);
    const request = this.toRequest();
    const existing = this.existing();
    const save$: Observable<CampaignDetail> = existing
      ? this.campaigns.update(existing.id, { ...request, version: existing.version })
      : this.campaigns.create(request);

    save$
      .pipe(
        // If the submit step fails, the draft is already saved; retrying must update it, not create another.
        tap((saved) => this.existing.set(saved)),
        switchMap((saved) => (submit ? this.campaigns.transition(saved.id, { action: 'SUBMIT' }) : of(saved))),
      )
      .subscribe({
        next: (saved) => this.router.navigate(['/campaigns', saved.id]),
        error: (err) => {
          this.saving.set(false);
          const apiError = toApiError(err);
          this.error.set(apiError.message);
          this.applyServerErrors(apiError.fieldErrors);
        },
      });
  }

  private applyServerErrors(fieldErrors: Record<string, string>): void {
    const unmapped: string[] = [];
    for (const [field, message] of Object.entries(fieldErrors)) {
      const control = field.startsWith('formData.')
        ? this.details.get(field.substring('formData.'.length))
        : CORE_FIELDS.includes(field)
          ? this.form.get(field)
          : null;
      if (control) {
        control.setErrors({ ...(control.errors ?? {}), server: message });
        control.markAsTouched();
      } else {
        unmapped.push(message);
      }
    }
    this.unmappedErrors.set(unmapped);
  }

  private toRequest(): CampaignRequest {
    const v = this.form.getRawValue();
    return {
      title: (v.title ?? '').trim(),
      description: v.description?.trim() || null,
      typeCode: v.typeCode ?? '',
      budget: Number(v.budget),
      region: v.region!,
      priority: v.priority!,
      startDate: v.startDate || null,
      endDate: v.endDate || null,
      formData: this.dynamicForms.toFormData(this.fields(), this.details.getRawValue()),
    };
  }

  private applyTemplate(code: string, values?: Record<string, unknown>): void {
    const template = this.templates().find((t) => t.code === code);
    const fields = template?.fields ?? [];
    const carried = values ?? this.details.getRawValue();
    this.form.setControl('details', this.dynamicForms.build(fields, carried));
    this.fields.set(fields);
    this.templateName.set(template?.name ?? '');
  }

  private loadExisting(id: number): void {
    this.campaigns.get(id).subscribe({
      next: (c) => {
        this.existing.set(c);
        if (!c.editable) {
          this.loadError.set(`${c.reference} can no longer be edited (status: ${c.status.toLowerCase()}).`);
          return;
        }
        if (!this.templates().some((t) => t.code === c.typeCode)) {
          this.loadError.set(`Campaign type ${c.typeCode} is no longer active.`);
          return;
        }
        this.form.patchValue(
          {
            title: c.title,
            description: c.description ?? '',
            budget: c.budget,
            region: c.region,
            priority: c.priority,
            startDate: c.startDate ?? '',
            endDate: c.endDate ?? '',
          },
          { emitEvent: false },
        );
        this.form.controls.typeCode.setValue(c.typeCode, { emitEvent: false });
        this.applyTemplate(c.typeCode, c.formData);
        this.form.updateValueAndValidity();
      },
      error: (err) => this.loadError.set(toApiError(err).message),
    });
  }
}
