import { Component } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../../core/services/auth.service';
import { ApiError } from '../../../core/models/api-error.model';
import { passwordMatchValidator } from '../../../shared/validators/password-match.validator';
import { safeReturnUrl } from '../../../core/utils/safe-return-url';

@Component({
  selector: 'app-register',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule, RouterLink],
  templateUrl: './register.component.html',
  styleUrl: './register.component.scss'
})
export class RegisterComponent {

  registerForm: FormGroup;
  isLoading = false;
  errorMessage: string | null = null;

  constructor(
    private fb: FormBuilder,
    private authService: AuthService,
    private router: Router,
    private route: ActivatedRoute
  ) {
    this.registerForm = this.fb.group(
      {
        username: ['', [Validators.required, Validators.minLength(1), Validators.maxLength(39), Validators.pattern(/^(?!-)(?!.*--)[a-zA-Z0-9-]+(?<!-)$/)]],
        email: ['', [Validators.required, Validators.email]],
        password: ['', [Validators.required, Validators.minLength(8), Validators.pattern(/^(?=.*[a-z])(?=.*[A-Z])(?=.*\d).+$/)]],
        confirmPassword: ['', Validators.required],
        fullName: ['']
      },
      { validators: passwordMatchValidator() }
    );
  }

  get f() {
    return this.registerForm.controls;
  }

  onSubmit(): void {
    if (this.registerForm.invalid) {
      this.registerForm.markAllAsTouched();
      return;
    }

    this.isLoading = true;
    this.errorMessage = null;

    const { confirmPassword, ...rest } = this.registerForm.value;
    const request = { ...rest, confirmPassword };

    this.authService.register(request).subscribe({
      next: () => {
        this.isLoading = false;
        const returnUrl = this.route.snapshot.queryParamMap.get('returnUrl');
        const safeReturn = safeReturnUrl(returnUrl);
        this.router.navigate(['/verify-email'], { queryParams: { email: request.email, returnUrl: safeReturn } });
      },
      error: (err: ApiError) => {
        this.isLoading = false;
        this.errorMessage = err.message;

        err.fieldErrors?.forEach(fieldError => {
          const control = this.registerForm.get(fieldError.field);
          if (control) {
            control.setErrors({ ...(control.errors ?? {}), server: fieldError.message });
          }
        });
      }
    });
  }
}
