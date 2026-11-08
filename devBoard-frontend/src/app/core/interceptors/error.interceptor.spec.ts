import { TestBed } from '@angular/core/testing';
import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router } from '@angular/router';
import { AuthService } from '../services/auth.service';
import { authInterceptor } from './auth.interceptor';
import { errorInterceptor } from './error.interceptor';

describe('errorInterceptor', () => {
  let http: HttpClient;
  let requests: HttpTestingController;
  let auth: AuthService;
  let router: jasmine.SpyObj<Router>;

  beforeEach(() => {
    router = jasmine.createSpyObj<Router>('Router', ['navigate'], { url: '/repositories' });
    router.navigate.and.returnValue(Promise.resolve(true));
    TestBed.configureTestingModule({ providers: [
      provideHttpClient(withInterceptors([authInterceptor, errorInterceptor])),
      provideHttpClientTesting(),
      { provide: Router, useValue: router }
    ] });
    http = TestBed.inject(HttpClient);
    requests = TestBed.inject(HttpTestingController);
    auth = TestBed.inject(AuthService);
    auth.setToken('test-session');
  });

  afterEach(() => {
    requests.verify();
    auth.removeToken();
  });

  it('returns to login with the current page when linking fails with an invalid session', () => {
    http.post('/api/boards/7/link-github', {}).subscribe({ error: error => {
      expect(error.status).toBe(401);
      expect(error.message).toBe('Autenticação necessária ou token inválido');
    } });
    const request = requests.expectOne('/api/boards/7/link-github');
    expect(request.request.headers.get('Authorization')).toBe('Bearer test-session');

    request.flush({ message: 'Autenticação necessária ou token inválido' }, { status: 401, statusText: 'Unauthorized' });

    expect(auth.getToken()).toBeNull();
    expect(router.navigate).toHaveBeenCalledOnceWith(['/login'], { queryParams: { returnUrl: '/repositories' } });
  });

  it('keeps invalid credentials on the login form without starting another navigation', () => {
    Object.defineProperty(router, 'url', { value: '/login?returnUrl=%2Frepositories' });
    http.post('/api/auth/login', {}).subscribe({ error: error => expect(error.status).toBe(401) });

    requests.expectOne('/api/auth/login').flush({ message: 'Credenciais inválidas' }, { status: 401, statusText: 'Unauthorized' });

    expect(auth.getToken()).toBeNull();
    expect(router.navigate).not.toHaveBeenCalled();
  });

  it('preserves the devBoard session when GitHub authorization has expired', () => {
    http.post('/api/boards/7/link-github', {}).subscribe({ error: error => {
      expect(error.status).toBe(403);
      expect(error.message).toBe('Autorização GitHub expirada');
    } });

    requests.expectOne('/api/boards/7/link-github').flush({ message: 'Autorização GitHub expirada' }, { status: 403, statusText: 'Forbidden' });

    expect(auth.getToken()).toBe('test-session');
    expect(router.navigate).not.toHaveBeenCalled();
  });

  it('preserves validation errors without redirecting', () => {
    const fieldErrors = [{ field: 'title', message: 'Título é obrigatório' }];
    http.post('/api/tasks', {}).subscribe({ error: error => expect(error.fieldErrors).toEqual(fieldErrors) });

    requests.expectOne('/api/tasks').flush({ message: 'Validação falhou', fieldErrors }, { status: 400, statusText: 'Bad Request' });

    expect(auth.getToken()).toBe('test-session');
    expect(router.navigate).not.toHaveBeenCalled();
  });
});
