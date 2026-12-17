import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';

import { toApiError } from '../../core/api-error';
import { AuthService } from '../../core/auth.service';

interface DemoUser {
  username: string;
  label: string;
}

@Component({
  selector: 'app-login',
  imports: [ReactiveFormsModule],
  template: `
    <div class="login-page">
      <section class="login-card">
        <h1 class="brand big">Campaign<span>Ops</span></h1>
        <p class="muted">Campaign requests, approvals and audit in one place.</p>

        <form [formGroup]="form" (ngSubmit)="submit()" novalidate>
          <label class="field">
            <span>Username</span>
            <input formControlName="username" autocomplete="username" data-testid="username" />
          </label>
          <label class="field">
            <span>Password</span>
            <input type="password" formControlName="password" autocomplete="current-password" data-testid="password" />
          </label>
          @if (error()) {
            <p class="alert alert-error" role="alert">{{ error() }}</p>
          }
          <button class="btn btn-primary block" type="submit" [disabled]="form.invalid || loading()">
            {{ loading() ? 'Signing in…' : 'Sign in' }}
          </button>
        </form>

        <div class="demo-users">
          <p class="muted small">Demo accounts (password <code>password123</code>):</p>
          <div class="chips">
            @for (u of demoUsers; track u.username) {
              <button type="button" class="chip" (click)="useDemo(u.username)">{{ u.label }}</button>
            }
          </div>
        </div>
      </section>
    </div>
  `,
})
export class LoginComponent {
  private readonly fb = inject(FormBuilder);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  readonly loading = signal(false);
  readonly error = signal<string | null>(null);

  readonly demoUsers: DemoUser[] = [
    { username: 'alice', label: 'alice · requester' },
    { username: 'bob', label: 'bob · marketing approver' },
    { username: 'carol', label: 'carol · finance' },
    { username: 'dave', label: 'dave · legal' },
    { username: 'erin', label: 'erin · executive' },
    { username: 'admin', label: 'admin' },
  ];

  readonly form = this.fb.nonNullable.group({
    username: ['', Validators.required],
    password: ['', Validators.required],
  });

  useDemo(username: string): void {
    this.form.setValue({ username, password: 'password123' });
  }

  submit(): void {
    if (this.form.invalid) return;
    this.loading.set(true);
    this.error.set(null);
    const { username, password } = this.form.getRawValue();
    this.auth.login(username, password).subscribe({
      next: () => {
        const returnUrl = this.route.snapshot.queryParamMap.get('returnUrl') ?? '/campaigns';
        this.router.navigateByUrl(returnUrl);
      },
      error: (err) => {
        this.loading.set(false);
        this.error.set(toApiError(err).message);
      },
    });
  }
}
