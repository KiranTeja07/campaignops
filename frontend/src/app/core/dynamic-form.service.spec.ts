import { TestBed } from '@angular/core/testing';

import { EMAIL_TEMPLATE } from '../../testing/fixtures';
import { DynamicFormService } from './dynamic-form.service';
import { FormField } from './models';

describe('DynamicFormService', () => {
  let service: DynamicFormService;
  const fields = EMAIL_TEMPLATE.fields;

  beforeEach(() => {
    service = TestBed.inject(DynamicFormService);
  });

  it('creates one control per field with type-appropriate defaults', () => {
    const form = service.build(fields);
    expect(Object.keys(form.controls)).toEqual(['audienceSegment', 'subjectLine', 'sendVolume', 'abTest']);
    expect(form.value).toEqual({ audienceSegment: '', subjectLine: '', sendVolume: null, abTest: false });
    expect(form.valid).toBeFalse();
  });

  it('prefills existing values', () => {
    const form = service.build(fields, { audienceSegment: 'LOYAL', subjectLine: 'Hi', sendVolume: 5000 });
    expect(form.valid).toBeTrue();
    expect(form.controls['abTest'].value).toBeFalse();
  });

  it('enforces numeric bounds, length and pattern constraints', () => {
    const form = service.build(fields, { audienceSegment: 'LOYAL', subjectLine: 'x'.repeat(121), sendVolume: 10 });
    expect(form.controls['sendVolume'].hasError('min')).toBeTrue();
    expect(form.controls['subjectLine'].hasError('maxlength')).toBeTrue();

    const coupon: FormField = { key: 'code', label: 'Code', type: 'TEXT', required: false, pattern: '^[A-Z0-9]{4,16}$' };
    const couponForm = service.build([coupon], { code: 'abc' });
    expect(couponForm.controls['code'].hasError('pattern')).toBeTrue();
  });

  it('requires at least one option for required multi-selects and true for required checkboxes', () => {
    const multi: FormField = { key: 'platforms', label: 'Platforms', type: 'MULTISELECT', required: true, options: ['A', 'B'] };
    const consent: FormField = { key: 'consent', label: 'Consent', type: 'CHECKBOX', required: true };
    const form = service.build([multi, consent]);
    expect(form.controls['platforms'].hasError('required')).toBeTrue();
    expect(form.controls['consent'].hasError('required')).toBeTrue();
    form.setValue({ platforms: ['A'], consent: true });
    expect(form.valid).toBeTrue();
  });

  it('maps form values to API form data, dropping empties and coercing numbers', () => {
    const data = service.toFormData(fields, { audienceSegment: 'LOYAL', subjectLine: '', sendVolume: '2500', abTest: false });
    expect(data).toEqual({ audienceSegment: 'LOYAL', sendVolume: 2500, abTest: false });
  });

  it('produces readable error messages', () => {
    const volume = fields[2];
    expect(service.errorMessage(volume, { required: true })).toBe('Send volume is required');
    expect(service.errorMessage(volume, { min: { min: 1000 } })).toBe('Send volume must be at least 1000');
    expect(service.errorMessage(volume, { server: 'Send volume is too high' })).toBe('Send volume is too high');
    expect(service.errorMessage(volume, null)).toBeNull();
  });
});
