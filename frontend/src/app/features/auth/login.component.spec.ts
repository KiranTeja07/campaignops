import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';

import { ALICE, signOut } from '../../../testing/fixtures';
import { LoginComponent } from './login.component';

describe('LoginComponent', () => {
  let fixture: ComponentFixture<LoginComponent>;
  let http: HttpTestingController;
  let router: Router;

  function setup(returnUrl: string | null = null): void {
    signOut();
    TestBed.configureTestingModule({
      imports: [LoginComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap(returnUrl ? { returnUrl } : {}) } } },
      ],
    });
    fixture = TestBed.createComponent(LoginComponent);
    http = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    fixture.detectChanges();
  }

  function el<T extends HTMLElement>(selector: string): T {
    return fixture.nativeElement.querySelector(selector) as T;
  }

  function type(selector: string, value: string): void {
    const input = el<HTMLInputElement>(selector);
    input.value = value;
    input.dispatchEvent(new Event('input'));
  }

  afterEach(() => {
    http.verify();
    signOut();
  });

  it('disables sign-in until both fields are filled', () => {
    setup();
    const button = el<HTMLButtonElement>('button[type=submit]');
    expect(button.disabled).toBeTrue();
    type('[data-testid=username]', 'alice');
    type('[data-testid=password]', 'password123');
    fixture.detectChanges();
    expect(button.disabled).toBeFalse();
  });

  it('signs in and returns to the requested page', () => {
    setup('/approvals');
    const navigate = spyOn(router, 'navigateByUrl').and.resolveTo(true);
    type('[data-testid=username]', 'alice');
    type('[data-testid=password]', 'password123');
    el<HTMLFormElement>('form').dispatchEvent(new Event('submit'));

    http.expectOne('/api/auth/login').flush({ token: 't', expiresAt: new Date(Date.now() + 60000).toISOString(), user: ALICE });

    expect(navigate).toHaveBeenCalledWith('/approvals');
  });

  it('fills credentials from a demo account chip', () => {
    setup();
    (fixture.nativeElement.querySelector('.chip') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(el<HTMLInputElement>('[data-testid=username]').value).toBe('alice');
    expect(el<HTMLInputElement>('[data-testid=password]').value).toBe('password123');
  });

  it('shows the server message when credentials are wrong', () => {
    setup();
    type('[data-testid=username]', 'alice');
    type('[data-testid=password]', 'nope');
    el<HTMLFormElement>('form').dispatchEvent(new Event('submit'));
    http
      .expectOne('/api/auth/login')
      .flush({ title: 'Unauthorized', detail: 'Invalid username or password' }, { status: 401, statusText: 'Unauthorized' });
    fixture.detectChanges();
    expect(el('[role=alert]').textContent).toContain('Invalid username or password');
    expect(el<HTMLButtonElement>('button[type=submit]').disabled).toBeFalse();
  });
});
