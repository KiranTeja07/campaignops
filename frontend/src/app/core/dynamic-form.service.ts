import { Injectable } from '@angular/core';
import { AbstractControl, FormControl, FormGroup, ValidationErrors, ValidatorFn, Validators } from '@angular/forms';

import { FormField } from './models';

/** Required validator for multi-selects, whose value is an array. */
export const nonEmptyArray: ValidatorFn = (control: AbstractControl): ValidationErrors | null =>
  Array.isArray(control.value) && control.value.length > 0 ? null : { required: true };

/**
 * Builds a reactive FormGroup from a campaign type's field definitions, mirroring the server-side
 * rules so users see errors before submitting. The server remains the source of truth.
 */
@Injectable({ providedIn: 'root' })
export class DynamicFormService {
  build(fields: FormField[], values: Record<string, unknown> = {}): FormGroup {
    const group: Record<string, FormControl> = {};
    for (const field of fields) {
      group[field.key] = new FormControl(this.initialValue(field, values[field.key]), this.validators(field));
    }
    return new FormGroup(group);
  }

  validators(field: FormField): ValidatorFn[] {
    const v: ValidatorFn[] = [];
    if (field.required) {
      v.push(field.type === 'MULTISELECT' ? nonEmptyArray : field.type === 'CHECKBOX' ? Validators.requiredTrue : Validators.required);
    }
    if (field.type === 'NUMBER') {
      if (field.min != null) v.push(Validators.min(field.min));
      if (field.max != null) v.push(Validators.max(field.max));
    }
    if (field.type === 'EMAIL') v.push(Validators.email);
    if (field.maxLength != null) v.push(Validators.maxLength(field.maxLength));
    if (field.pattern) v.push(Validators.pattern(field.pattern));
    return v;
  }

  /** Form values to the API's formData shape: empty values are dropped, numbers stay numbers. */
  toFormData(fields: FormField[], value: Record<string, unknown>): Record<string, unknown> {
    const out: Record<string, unknown> = {};
    for (const field of fields) {
      const v = value[field.key];
      if (v === null || v === undefined || v === '' || (Array.isArray(v) && v.length === 0)) {
        continue;
      }
      out[field.key] = field.type === 'NUMBER' ? Number(v) : v;
    }
    return out;
  }

  errorMessage(field: FormField, errors: ValidationErrors | null): string | null {
    if (!errors) return null;
    if (errors['required']) return `${field.label} is required`;
    if (errors['min']) return `${field.label} must be at least ${field.min}`;
    if (errors['max']) return `${field.label} must be at most ${field.max}`;
    if (errors['email']) return `${field.label} must be a valid email address`;
    if (errors['maxlength']) return `${field.label} must be at most ${field.maxLength} characters`;
    if (errors['pattern']) return `${field.label} has an invalid format`;
    if (errors['server']) return errors['server'] as string;
    return `${field.label} is invalid`;
  }

  private initialValue(field: FormField, value: unknown): unknown {
    if (value !== undefined && value !== null) return value;
    switch (field.type) {
      case 'MULTISELECT':
        return [];
      case 'CHECKBOX':
        return false;
      case 'NUMBER':
        return null;
      default:
        return '';
    }
  }
}
