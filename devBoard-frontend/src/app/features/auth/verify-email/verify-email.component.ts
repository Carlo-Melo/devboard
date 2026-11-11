import { Component, OnDestroy } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AuthService } from '../../../core/services/auth.service';
import { ApiError } from '../../../core/models/api-error.model';
import { safeReturnUrl } from '../../../core/utils/safe-return-url';

@Component({
  selector: 'app-verify-email', standalone: true,
  imports: [CommonModule, ReactiveFormsModule, RouterLink],
  templateUrl: './verify-email.component.html',
  styleUrl: './verify-email.component.scss'
})
export class VerifyEmailComponent implements OnDestroy {
  form = this.fb.nonNullable.group({
    email: [this.route.snapshot.queryParamMap.get('email') ?? '', [Validators.required, Validators.email]],
    code: ['', [Validators.required, Validators.pattern(/^[0-9]{8}$/)]],
    password: ['', Validators.required]
  });
  message = '';
  error = '';
  busy = false;
  verified = false;
  private noticeTimer: ReturnType<typeof setTimeout> | undefined;

  get returnUrl(): string | null {
    return safeReturnUrl(this.route.snapshot.queryParamMap.get('returnUrl'));
  }

  constructor(private fb: FormBuilder, private route: ActivatedRoute, private auth: AuthService) {}

  verify(): void {
    if (this.busy) return;
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      this.showNotice('Informe um email válido, o código de 8 dígitos e a senha da conta.', true);
      return;
    }
    clearTimeout(this.noticeTimer);
    this.busy = true; this.error = ''; this.message = '';
    const { email, code, password } = this.form.getRawValue();
    this.auth.verifyEmail(email, code, password).subscribe({
      next: response => { this.busy = false; this.verified = true; this.message = response.message; },
      error: (err: ApiError) => { this.busy = false; this.showNotice(err.message, true); }
    });
  }

  resend(): void {
    if (this.busy) return;
    if (this.form.controls.email.invalid) {
      this.form.controls.email.markAsTouched();
      this.showNotice('Informe um email válido para solicitar outro código.', true);
      return;
    }
    clearTimeout(this.noticeTimer);
    this.busy = true; this.error = ''; this.message = '';
    this.auth.resendVerification(this.form.controls.email.value).subscribe({
      next: response => { this.busy = false; this.showNotice(response.message, false); },
      error: (err: ApiError) => { this.busy = false; this.showNotice(err.message, true); }
    });
  }

  private showNotice(text: string, isError: boolean): void {
    clearTimeout(this.noticeTimer);
    this.error = isError ? text : '';
    this.message = isError ? '' : text;
    this.noticeTimer = setTimeout(() => { this.error = ''; this.message = ''; }, 5000);
  }

  ngOnDestroy(): void { clearTimeout(this.noticeTimer); }
}
