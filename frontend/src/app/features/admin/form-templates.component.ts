import { Component, inject, signal } from '@angular/core';
import { FormArray, FormBuilder, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';

import { AdminService } from '../../core/admin.service';
import { toApiError } from '../../core/api-error';
import { FIELD_TYPES, FieldType, FormField, FormTemplate, FormTemplateRequest } from '../../core/models';
import { HumanizePipe } from '../../shared/humanize.pipe';

const OPTION_TYPES: FieldType[] = ['SELECT', 'MULTISELECT'];
const TEXT_TYPES: FieldType[] = ['TEXT', 'TEXTAREA', 'EMAIL'];

@Component({
  selector: 'app-form-templates',
  imports: [ReactiveFormsModule, HumanizePipe],
  templateUrl: './form-templates.component.html',
})
export class FormTemplatesComponent {
  private readonly admin = inject(AdminService);
  private readonly fb = inject(FormBuilder);

  readonly fieldTypes = FIELD_TYPES;
  readonly templates = signal<FormTemplate[]>([]);
  readonly selected = signal<FormTemplate | null>(null);
  readonly editing = signal(false);
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);
  readonly fieldErrors = signal<string[]>([]);
  readonly flash = signal<string | null>(null);

  readonly form = this.fb.nonNullable.group({
    code: ['', [Validators.required, Validators.pattern(/^[A-Z][A-Z0-9_]{1,39}$/)]],
    name: ['', [Validators.required, Validators.maxLength(100)]],
    description: ['', Validators.maxLength(500)],
    active: [true],
    fields: this.fb.array<FormGroup>([]),
  });

  get fields(): FormArray<FormGroup> {
    return this.form.controls.fields;
  }

  constructor() {
    this.reload();
  }

  reload(selectCode?: string): void {
    this.admin.listTemplates().subscribe({
      next: (list) => {
        this.templates.set(list);
        const code = selectCode ?? this.selected()?.code;
        this.selected.set(list.find((t) => t.code === code) ?? null);
      },
      error: (err) => this.error.set(toApiError(err).message),
    });
  }

  select(t: FormTemplate): void {
    this.selected.set(t);
    this.editing.set(false);
    this.flash.set(null);
  }

  newTemplate(): void {
    this.selected.set(null);
    this.startEdit(null);
  }

  startEdit(t: FormTemplate | null): void {
    this.error.set(null);
    this.fieldErrors.set([]);
    this.flash.set(null);
    this.fields.clear();
    this.form.reset({ code: t?.code ?? '', name: t?.name ?? '', description: t?.description ?? '', active: t?.active ?? true });
    if (t) {
      this.form.controls.code.disable();
      t.fields.forEach((f) => this.fields.push(this.fieldGroup(f)));
    } else {
      this.form.controls.code.enable();
      this.addField();
    }
    this.editing.set(true);
  }

  addField(): void {
    this.fields.push(this.fieldGroup());
  }

  removeField(index: number): void {
    this.fields.removeAt(index);
  }

  move(index: number, delta: number): void {
    const target = index + delta;
    if (target < 0 || target >= this.fields.length) return;
    const control = this.fields.at(index);
    this.fields.removeAt(index);
    this.fields.insert(target, control);
  }

  typeOf(index: number): FieldType {
    return this.fields.at(index).controls['type'].value as FieldType;
  }

  usesOptions(index: number): boolean {
    return OPTION_TYPES.includes(this.typeOf(index));
  }

  usesRange(index: number): boolean {
    return this.typeOf(index) === 'NUMBER';
  }

  usesText(index: number): boolean {
    return TEXT_TYPES.includes(this.typeOf(index));
  }

  cancel(): void {
    this.editing.set(false);
  }

  save(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.fields.length === 0) {
      this.error.set(this.fields.length === 0 ? 'Add at least one field.' : 'Fix the highlighted fields.');
      return;
    }
    const v = this.form.getRawValue();
    const request: FormTemplateRequest = {
      code: v.code,
      name: v.name.trim(),
      description: v.description.trim() || null,
      active: v.active,
      fields: this.fields.controls.map((g, i) => this.toField(g.getRawValue(), i)),
    };
    const existing = this.selected();
    this.saving.set(true);
    this.error.set(null);
    this.fieldErrors.set([]);
    (existing ? this.admin.updateTemplate(existing.code, request) : this.admin.createTemplate(request)).subscribe({
      next: (saved) => {
        this.saving.set(false);
        this.editing.set(false);
        this.flash.set(`Saved ${saved.name} (version ${saved.version}).`);
        this.reload(saved.code);
      },
      error: (err) => {
        this.saving.set(false);
        const e = toApiError(err);
        this.error.set(e.message);
        this.fieldErrors.set(Object.entries(e.fieldErrors).map(([field, msg]) => `${field}: ${msg}`));
      },
    });
  }

  private toField(raw: Record<string, unknown>, index: number): FormField {
    const type = raw['type'] as FieldType;
    const num = (value: unknown): number | null => (value === null || value === '' || value === undefined ? null : Number(value));
    const text = (value: unknown): string | null => ((value as string | null)?.trim() ? (value as string).trim() : null);
    return {
      key: String(raw['key'] ?? '').trim() || `field${index + 1}`,
      label: String(raw['label'] ?? '').trim(),
      type,
      required: !!raw['required'],
      options: OPTION_TYPES.includes(type)
        ? String(raw['options'] ?? '')
            .split(',')
            .map((o) => o.trim())
            .filter(Boolean)
        : null,
      min: type === 'NUMBER' ? num(raw['min']) : null,
      max: type === 'NUMBER' ? num(raw['max']) : null,
      maxLength: TEXT_TYPES.includes(type) ? num(raw['maxLength']) : null,
      pattern: TEXT_TYPES.includes(type) ? text(raw['pattern']) : null,
      placeholder: text(raw['placeholder']),
      helpText: text(raw['helpText']),
    };
  }

  private fieldGroup(f?: FormField): FormGroup {
    return this.fb.group({
      key: [f?.key ?? '', [Validators.required, Validators.pattern(/^[a-z][a-zA-Z0-9]{0,39}$/)]],
      label: [f?.label ?? '', [Validators.required, Validators.maxLength(80)]],
      type: [f?.type ?? 'TEXT', Validators.required],
      required: [f?.required ?? false],
      options: [(f?.options ?? []).join(', ')],
      min: [f?.min ?? null],
      max: [f?.max ?? null],
      maxLength: [f?.maxLength ?? null],
      pattern: [f?.pattern ?? ''],
      placeholder: [f?.placeholder ?? ''],
      helpText: [f?.helpText ?? ''],
    });
  }
}
