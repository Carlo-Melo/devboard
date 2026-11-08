import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { GithubCallbackComponent } from './github-callback.component';
import { AuthService } from '../../../core/services/auth.service';
import { of } from 'rxjs';

describe('GithubCallbackComponent', () => {
  let authServiceSpy: jasmine.SpyObj<AuthService>;

  beforeEach(async () => {
    authServiceSpy = jasmine.createSpyObj('AuthService', ['setToken', 'confirmGithubLink']);

    await TestBed.configureTestingModule({
      imports: [GithubCallbackComponent],
      providers: [
        { provide: AuthService, useValue: authServiceSpy },
        provideRouter([{ path: '', component: GithubCallbackComponent }])
      ]
    }).compileComponents();
  });

  afterEach(() => {
    window.location.hash = '';
  });

  function createComponent() {
    const fixture = TestBed.createComponent(GithubCallbackComponent);
    fixture.detectChanges();
    return fixture;
  }

  it('should store the token and navigate to returnUrl from the fragment', () => {
    window.location.hash = '#token=jwt-fake&expiresAt=2026-01-01T00%3A00%3A00&returnUrl=%2Fboards%2F1';

    const router = TestBed.inject(Router);
    const navigateSpy = spyOn(router, 'navigateByUrl').and.resolveTo(true);

    const fixture = createComponent();

    expect(authServiceSpy.setToken).toHaveBeenCalledWith('jwt-fake');
    expect(navigateSpy).toHaveBeenCalledWith('/boards/1');
    expect(fixture.componentInstance.errorMessage).toBeNull();
  });

  it('should default to /projects when the fragment has no returnUrl', () => {
    window.location.hash = '#token=jwt-fake&expiresAt=2026-01-01T00%3A00%3A00';

    const router = TestBed.inject(Router);
    const navigateSpy = spyOn(router, 'navigateByUrl').and.resolveTo(true);

    createComponent();

    expect(navigateSpy).toHaveBeenCalledWith('/projects');
  });

  it('should show an error and skip navigation when the fragment has no token', () => {
    window.location.hash = '';

    const router = TestBed.inject(Router);
    const navigateSpy = spyOn(router, 'navigateByUrl');

    const fixture = createComponent();

    expect(authServiceSpy.setToken).not.toHaveBeenCalled();
    expect(navigateSpy).not.toHaveBeenCalled();
    expect(fixture.componentInstance.errorMessage).toContain('GitHub');
  });

  it('does not return to the callback and removes the token from the address', () => {
    window.location.hash = '#token=jwt-fake&returnUrl=%2Fauth%2Fgithub%2Fcallback';
    const navigateSpy = spyOn(TestBed.inject(Router), 'navigateByUrl').and.resolveTo(true);

    createComponent();

    expect(authServiceSpy.setToken).toHaveBeenCalledWith('jwt-fake');
    expect(window.location.hash).toBe('');
    expect(navigateSpy).toHaveBeenCalledWith('/projects');
  });

  it('shows an error if navigation is rejected', async () => {
    window.location.hash = '#token=jwt-fake';
    spyOn(TestBed.inject(Router), 'navigateByUrl').and.resolveTo(false);

    const fixture = createComponent();
    await fixture.whenStable();

    expect(fixture.componentInstance.errorMessage).toContain('Não foi possível abrir');
  });

  it('requires explicit confirmation before linking GitHub', () => {
    window.location.hash = '#link=confirm';
    authServiceSpy.confirmGithubLink.and.returnValue(of({success: true, message: 'Conectado'}));
    spyOn(TestBed.inject(Router), 'navigateByUrl').and.resolveTo(true);
    const fixture = createComponent();
    expect(fixture.componentInstance.confirmLink).toBeTrue();
    expect(authServiceSpy.confirmGithubLink).not.toHaveBeenCalled();
    fixture.componentInstance.confirm();
    expect(authServiceSpy.confirmGithubLink).toHaveBeenCalled();
  });

  it('orienta conta local e preserva destino interno', () => {
    window.location.hash = '#error=local-account&returnUrl=%2Finvites%2Fabc';
    const fixture = createComponent();
    expect(fixture.componentInstance.localAccountRequired).toBeTrue();
    expect(fixture.componentInstance.returnUrl).toBe('/invites/abc');
  });
});
