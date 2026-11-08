import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';
import { ApiError } from '../models/api-error.model';
import { AuthService } from '../services/auth.service';

export const errorInterceptor: HttpInterceptorFn = (req, next) => {
  const authService = inject(AuthService);
  const router = inject(Router);

  return next(req).pipe(
    catchError((error: HttpErrorResponse) => {
      const body = error.error ?? {};

      const apiError: ApiError = {
        status: error.status,
        message: body.message ?? 'Erro inesperado. Tente novamente.',
        fieldErrors: body.fieldErrors,
        retryAfterSeconds: error.headers.get('Retry-After') ? Number(error.headers.get('Retry-After')) : undefined
      };

      if (error.status === 401) {
        authService.removeToken();
        if (router.url.split('?')[0] !== '/login') {
          void router.navigate(['/login'], { queryParams: { returnUrl: router.url } });
        }
      }

      return throwError(() => apiError);
    })
  );
};
