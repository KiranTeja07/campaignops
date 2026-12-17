import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { ALICE, signIn, signOut } from '../../testing/fixtures';
import { authInterceptor } from './auth.interceptor';
import { AuthService } from './auth.service';

describe('authInterceptor', () => {
  let http: HttpClient;
  let backend: HttpTestingController;
  let auth: AuthService;

  beforeEach(() => {
    signIn(ALICE, 'jwt-123');
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withInterceptors([authInterceptor])), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
    auth = TestBed.inject(AuthService);
  });

  afterEach(() => {
    backend.verify();
    signOut();
  });

  it('adds the bearer token to API calls', () => {
    http.get('/api/campaigns').subscribe();
    expect(backend.expectOne('/api/campaigns').request.headers.get('Authorization')).toBe('Bearer jwt-123');
  });

  it('does not send the token to the login endpoint or to other hosts', () => {
    http.post('/api/auth/login', {}).subscribe();
    http.get('https://example.com/data').subscribe();
    expect(backend.expectOne('/api/auth/login').request.headers.has('Authorization')).toBeFalse();
    expect(backend.expectOne('https://example.com/data').request.headers.has('Authorization')).toBeFalse();
  });

  it('logs out when the API rejects the token', () => {
    const logout = spyOn(auth, 'logout');
    let status = 0;
    http.get('/api/campaigns').subscribe({ error: (e) => (status = e.status) });
    backend.expectOne('/api/campaigns').flush({}, { status: 401, statusText: 'Unauthorized' });
    expect(status).toBe(401);
    expect(logout).toHaveBeenCalled();
  });

  it('keeps the session on a failed login or a forbidden action', () => {
    const logout = spyOn(auth, 'logout');
    http.post('/api/auth/login', {}).subscribe({ error: () => undefined });
    backend.expectOne('/api/auth/login').flush({}, { status: 401, statusText: 'Unauthorized' });
    http.get('/api/users').subscribe({ error: () => undefined });
    backend.expectOne('/api/users').flush({}, { status: 403, statusText: 'Forbidden' });
    expect(logout).not.toHaveBeenCalled();
  });
});
