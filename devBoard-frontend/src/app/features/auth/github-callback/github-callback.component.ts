import { Component, OnInit } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../../core/services/auth.service';
import { safeReturnUrl } from '../../../core/utils/safe-return-url';

@Component({
  selector: 'app-github-callback',
  standalone: true,
  imports: [CommonModule, RouterLink],
  templateUrl: './github-callback.component.html',
  styleUrl: '../auth-shared.scss'
})
export class GithubCallbackComponent implements OnInit {

  errorMessage: string | null = null;
  confirmLink = false;
  localAccountRequired = false;
  returnUrl = '/projects';

  constructor(
    private authService: AuthService,
    private router: Router
  ) {}

  ngOnInit(): void {
    const fragment = new URLSearchParams(window.location.hash.replace(/^#/, ''));
    const target = fragment.get('returnUrl') ?? '/projects';
    this.returnUrl = safeReturnUrl(target) ?? '/projects';
    if (fragment.get('error') === 'local-account') {
      this.localAccountRequired = true;
      window.history.replaceState(null, '', window.location.pathname);
      return;
    }
    if (fragment.get('link') === 'confirm') {
      this.confirmLink = true;
      window.history.replaceState(null, '', window.location.pathname);
      return;
    }
    const token = fragment.get('token');

    if (!token) {
      this.errorMessage = 'Não foi possível concluir o login com o GitHub.';
      return;
    }

    this.authService.setToken(token);
    window.history.replaceState(null, '', window.location.pathname);
    void this.router.navigateByUrl(this.returnUrl).then(success => {
      if (!success) this.errorMessage = 'Não foi possível abrir a página solicitada. Tente entrar novamente.';
    }).catch(() => {
      this.errorMessage = 'Não foi possível abrir a página solicitada. Tente entrar novamente.';
    });
  }

  confirm(): void {
    this.authService.confirmGithubLink().subscribe({
      next: () => this.router.navigateByUrl('/repositories'),
      error: err => this.errorMessage = err.message
    });
  }
}
