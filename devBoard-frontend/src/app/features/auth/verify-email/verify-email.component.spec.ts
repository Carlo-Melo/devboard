import { TestBed } from '@angular/core/testing';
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
    expect(auth.verifyEmail).toHaveBeenCalledWith('a@example.com', '12345678', 'Password123');
    expect(fixture.componentInstance.verified).toBeTrue();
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
});
