import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, Router, RouterStateSnapshot, provideRouter } from '@angular/router';
import { firstValueFrom, of, throwError } from 'rxjs';
import { AuthService } from '../services/auth.service';
import { authGuard } from './auth.guard';
import { UserResponse } from '../models/auth.models';

describe('authGuard', () => {
  let auth: jasmine.SpyObj<AuthService>;
  beforeEach(() => {
    auth = jasmine.createSpyObj('AuthService', ['isAuthenticated', 'getMe']);
    TestBed.configureTestingModule({providers: [provideRouter([]), {provide: AuthService, useValue: auth}]});
  });
  it('não aceita token antigo recusado pelo servidor', async () => {
    auth.isAuthenticated.and.returnValue(true);
    auth.getMe.and.returnValue(throwError(() => ({status: 401})));
    const result = TestBed.runInInjectionContext(() => authGuard({} as ActivatedRouteSnapshot, {url: '/projects'} as RouterStateSnapshot));
    const target = await firstValueFrom(result as any);
    expect(TestBed.inject(Router).serializeUrl(target as any)).toContain('/login');
  });
  it('permite usuário confirmado pelo servidor', async () => {
    auth.isAuthenticated.and.returnValue(true);
    auth.getMe.and.returnValue(of({id: 1, username: 'user', email: 'a@example.com', authProvider: 'TRADITIONAL', githubConnected: false} as UserResponse));
    const result = TestBed.runInInjectionContext(() => authGuard({} as ActivatedRouteSnapshot, {url: '/projects'} as RouterStateSnapshot));
    expect(await firstValueFrom(result as any)).toBeTrue();
  });
});
