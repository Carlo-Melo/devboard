import { ThemeService } from './core/services/theme.service';
import { Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { Router } from '@angular/router';
import { CommonModule } from '@angular/common';
import { AppShellComponent } from './shared/components/app-shell/app-shell.component';
import { LiquidBackgroundComponent } from './shared/components/liquid-background/liquid-background.component';

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [RouterOutlet, CommonModule, AppShellComponent, LiquidBackgroundComponent],
  templateUrl: './app.component.html',
  styleUrl: './app.component.scss'
})
export class AppComponent {
  title = 'devBoard-frontend';
  constructor(public router: Router, private readonly theme: ThemeService) {}
  get isWorkspace(): boolean {
    return /^\/(projects|boards|tasks|repositories)(\/|\?|$)/.test(this.router.url);
  }
}
