import { HttpErrorResponse } from '@angular/common/http';

import { FieldViolation, ProblemDetail } from './models';

export interface ApiError {
  message: string;
  fieldErrors: Record<string, string>;
}

/** Turns an RFC 7807 problem response into a headline plus per-field messages. */
export function toApiError(err: unknown): ApiError {
  if (err instanceof HttpErrorResponse) {
    const problem = (err.error ?? {}) as ProblemDetail;
    const fieldErrors: Record<string, string> = {};
    (problem.errors ?? []).forEach((v: FieldViolation) => (fieldErrors[v.field] = v.message));
    if (err.status === 0) {
      return { message: 'Cannot reach the server. Is the backend running?', fieldErrors };
    }
    return { message: problem.detail ?? problem.title ?? `Request failed (${err.status})`, fieldErrors };
  }
  return { message: 'Something went wrong', fieldErrors: {} };
}
