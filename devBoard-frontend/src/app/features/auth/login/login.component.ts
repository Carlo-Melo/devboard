import { Component, OnDestroy } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../../core/services/auth.service';
import { ApiError } from '../../../core/models/api-error.model';
import { safeReturnUrl } from '../../../core/utils/safe-return-url';

@Component({
  selector: 'app-login',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule, RouterLink],
  templateUrl: './login.component.html',
  styleUrl: './login.component.scss'
})
export class LoginComponent implements OnDestroy {

  showPassword = false;
  loginForm: FormGroup;
  isLoading = false;
  errorMessage: string | null = null;
  private errorTimer: ReturnType<typeof setTimeout> | undefined;

  constructor(
    private fb: FormBuilder,
    private authService: AuthService,
    private router: Router,
    private route: ActivatedRoute
  ) {
    this.loginForm = this.fb.group({
      emailOrUsername: ['', Validators.required],
      password: ['', Validators.required]
    });
  }

  get f() {
    return this.loginForm.controls;
  }

  get returnUrl(): string | null {
    return safeReturnUrl(this.route.snapshot.queryParamMap.get('returnUrl'));
  }

  onGithubLogin(): void {
    const returnUrl = this.returnUrl ?? undefined;
    this.authService.loginWithGithub(returnUrl);
  }

  onSubmit(): void {
    if (this.isLoading) return;
    if (this.loginForm.invalid) {
      this.loginForm.markAllAsTouched();
      return;
    }

    this.isLoading = true;
    clearTimeout(this.errorTimer);
    this.errorMessage = null;

    this.authService.login(this.loginForm.value).subscribe({
      next: () => {
        const returnUrl = this.returnUrl ?? '/projects';
        this.router.navigateByUrl(returnUrl);
      },
      error: (err: ApiError) => {
        this.isLoading = false;
        this.errorMessage = err.status === 401
          ? `${err.message}. Esta tentativa conta para o limite de login.`
          : err.message;
        this.errorTimer = setTimeout(() => { this.errorMessage = null; }, 5000);
      }
    });
  }

  ngOnDestroy(): void {
    clearTimeout(this.errorTimer);
  }
}
