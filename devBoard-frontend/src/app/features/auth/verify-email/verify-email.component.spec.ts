import { fakeAsync, TestBed, tick } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { AuthService } from '../../../core/services/auth.service';
import { VerifyEmailComponent } from './verify-email.component';

describe('VerifyEmailComponent', () => {
  let auth: jasmine.SpyObj<AuthService>;
  beforeEach(async () => {
    auth = jasmine.createSpyObj('AuthService', ['verifyEmail', 'resendVerification']);
    await TestBed.configureTestingModule({imports: [VerifyEmailComponent], providers: [provideRouter([]), {provide: AuthService, useValue: auth}]}).compileComponents();
  });
  it('envia email, código e senha e apresenta confirmação', () => {
    auth.verifyEmail.and.returnValue(of({success: true, message: 'Email verificado'}));
    const fixture = TestBed.createComponent(VerifyEmailComponent);
    fixture.componentInstance.form.setValue({email: 'a@example.com', code: '12345678', password: 'Password123'});
    fixture.componentInstance.verify();
    fixture.detectChanges();
    expect(auth.verifyEmail).toHaveBeenCalledWith('a@example.com', '12345678', 'Password123');
    expect(fixture.componentInstance.verified).toBeTrue();
    expect(fixture.nativeElement.querySelector('h1').textContent).toContain('Email verificado');
    expect(fixture.nativeElement.querySelector('.login-button').getAttribute('href')).toBe('/login');
    expect(fixture.nativeElement.querySelector('form')).toBeNull();
    expect(fixture.nativeElement.textContent).not.toContain('Informe o código recebido');
  });
  it('mostra erros e permite solicitar outro código', () => {
    auth.verifyEmail.and.returnValue(throwError(() => ({status: 400, message: 'Código inválido ou expirado'})));
    auth.resendVerification.and.returnValue(of({success: true, message: 'Solicitação recebida'}));
    const fixture = TestBed.createComponent(VerifyEmailComponent);
    fixture.componentInstance.form.setValue({email: 'a@example.com', code: '12345678', password: 'Password123'});
    fixture.componentInstance.verify();
    expect(fixture.componentInstance.error).toContain('expirado');
    fixture.componentInstance.resend();
    expect(auth.resendVerification).toHaveBeenCalledWith('a@example.com');
    expect(fixture.componentInstance.message).toBe('Solicitação recebida');
  });
  it('exibe e remove avisos temporários nas duas ações', fakeAsync(() => {
    auth.verifyEmail.and.returnValue(throwError(() => ({status: 400, message: 'Código inválido'})));
    auth.resendVerification.and.returnValue(of({success: true, message: 'Solicitação recebida'}));
    const fixture = TestBed.createComponent(VerifyEmailComponent);
    fixture.componentInstance.form.setValue({email: 'a@example.com', code: '12345678', password: 'Password123'});
    fixture.componentInstance.verify();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="alert"]').textContent).toContain('Código inválido');
    tick(5000);
    expect(fixture.componentInstance.error).toBe('');
    fixture.componentInstance.resend();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="status"]').textContent).toContain('Solicitação recebida');
    tick(5000);
    expect(fixture.componentInstance.message).toBe('');
  }));
});
