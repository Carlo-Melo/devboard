import { Component } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { safeReturnUrl } from '../../../core/utils/safe-return-url';
import { AuthService } from '../../../core/services/auth.service';
import { ApiError } from '../../../core/models/api-error.model';

@Component({
  selector: 'app-forgot-password',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule, RouterLink],
  templateUrl: './forgot-password.component.html',
  styleUrl: './forgot-password.component.scss'
})
export class ForgotPasswordComponent {

  form: FormGroup;
  isLoading = false;
  errorMessage: string | null = null;
  submitted = false;

  constructor(
    private fb: FormBuilder,
    private authService: AuthService,
    private route: ActivatedRoute
  ) {
    this.form = this.fb.group({
      email: ['', [Validators.required, Validators.email]],
      accountType: [this.route.snapshot.queryParamMap.get('accountType') === 'GITHUB' ? 'GITHUB' : 'TRADITIONAL', Validators.required]
    });
  }

  get f() {
    return this.form.controls;
  }

  get returnUrl(): string | null { return safeReturnUrl(this.route.snapshot.queryParamMap.get('returnUrl')); }

  onSubmit(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }

    this.isLoading = true;
    this.errorMessage = null;

    this.authService.forgotPassword({ ...this.form.value, returnUrl: this.returnUrl }).subscribe({
      next: () => {
        this.isLoading = false;
        this.submitted = true;
      },
      error: (err: ApiError) => {
        this.isLoading = false;
        this.errorMessage = err.message;
      }
    });
  }
}
