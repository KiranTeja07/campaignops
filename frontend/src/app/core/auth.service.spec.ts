import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';

import { ALICE, CAROL, signIn, signOut } from '../../testing/fixtures';
import { AuthService } from './auth.service';

describe('AuthService', () => {
  let http: HttpTestingController;

  function setup(): AuthService {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    return TestBed.inject(AuthService);
  }

  afterEach(() => {
    http.verify();
    signOut();
  });

  it('starts signed out when nothing is stored', () => {
    signOut();
    const auth = setup();
    expect(auth.isLoggedIn()).toBeFalse();
    expect(auth.token).toBeNull();
  });

  it('stores the session after a successful login', () => {
    signOut();
    const auth = setup();
    const expiresAt = new Date(Date.now() + 3_600_000).toISOString();

    auth.login('carol', 'password123').subscribe();
    const req = http.expectOne('/api/auth/login');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ username: 'carol', password: 'password123' });
    req.flush({ token: 'jwt-abc', expiresAt, user: CAROL });

    expect(auth.isLoggedIn()).toBeTrue();
    expect(auth.token).toBe('jwt-abc');
    expect(auth.user()?.username).toBe('carol');
    expect(auth.hasRole('APPROVER')).toBeTrue();
    expect(auth.hasRole('ADMIN')).toBeFalse();
    expect(JSON.parse(localStorage.getItem('campaignops.session')!).token).toBe('jwt-abc');
  });

  it('restores a stored session', () => {
    signIn(ALICE, 'stored');
    const auth = setup();
    expect(auth.token).toBe('stored');
    expect(auth.user()?.displayName).toBe('Alice Fernandes');
  });

  it('discards an expired session', () => {
    localStorage.setItem(
      'campaignops.session',
      JSON.stringify({ token: 'old', expiresAt: new Date(Date.now() - 1000).toISOString(), user: ALICE }),
    );
    const auth = setup();
    expect(auth.isLoggedIn()).toBeFalse();
    expect(localStorage.getItem('campaignops.session')).toBeNull();
  });

  it('clears the session and redirects to login on logout', () => {
    signIn(ALICE);
    const auth = setup();
    const navigate = spyOn(TestBed.inject(Router), 'navigate').and.resolveTo(true);

    auth.logout();

    expect(auth.isLoggedIn()).toBeFalse();
    expect(localStorage.getItem('campaignops.session')).toBeNull();
    expect(navigate).toHaveBeenCalledWith(['/login']);
  });
});
