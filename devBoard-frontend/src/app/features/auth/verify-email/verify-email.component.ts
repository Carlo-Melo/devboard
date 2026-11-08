import { Component } from '@angular/core';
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
  styleUrl: '../register/register.component.scss'
})
export class VerifyEmailComponent {
  form = this.fb.nonNullable.group({
    email: [this.route.snapshot.queryParamMap.get('email') ?? '', [Validators.required, Validators.email]],
    code: ['', [Validators.required, Validators.pattern(/^[0-9]{8}$/)]],
    password: ['', Validators.required]
  });
  message = '';
  error = '';
  busy = false;
  verified = false;

  get returnUrl(): string | null {
    return safeReturnUrl(this.route.snapshot.queryParamMap.get('returnUrl'));
  }

  constructor(private fb: FormBuilder, private route: ActivatedRoute, private auth: AuthService) {}

  verify(): void {
    if (this.form.invalid || this.busy) { this.form.markAllAsTouched(); return; }
    this.busy = true; this.error = ''; this.message = '';
    const { email, code, password } = this.form.getRawValue();
    this.auth.verifyEmail(email, code, password).subscribe({
      next: response => { this.busy = false; this.verified = true; this.message = response.message; },
      error: (err: ApiError) => { this.busy = false; this.error = err.message; }
    });
  }

  resend(): void {
    if (this.form.controls.email.invalid || this.busy) { this.form.controls.email.markAsTouched(); return; }
    this.busy = true; this.error = ''; this.message = '';
    this.auth.resendVerification(this.form.controls.email.value).subscribe({
      next: response => { this.busy = false; this.message = response.message; },
      error: (err: ApiError) => { this.busy = false; this.error = err.message; }
    });
  }
}
