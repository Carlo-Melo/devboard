import { DOCUMENT } from '@angular/common';
import { Injectable, Inject } from '@angular/core';

export type Theme = 'dark' | 'light';

@Injectable({ providedIn: 'root' })
export class ThemeService {
  private readonly storageKey = 'devboardTheme';
  private readonly animationStorageKey = 'devboardBackgroundAnimation';
  theme: Theme = 'dark';
  backgroundAnimationEnabled = true;

  constructor(@Inject(DOCUMENT) private readonly document: Document) {
    try {
      const storage = this.document.defaultView?.localStorage;
      const saved = storage?.getItem(this.storageKey);
      if (saved === 'light' || saved === 'dark') this.theme = saved;
      this.backgroundAnimationEnabled = storage?.getItem(this.animationStorageKey) !== 'off';
    } catch { /* Storage may be blocked by the browser. */ }
    this.apply();
    this.applyBackgroundAnimation();
  }

  setLightMode(enabled: boolean): void {
    this.theme = enabled ? 'light' : 'dark';
    this.apply();
    try { this.document.defaultView?.localStorage.setItem(this.storageKey, this.theme); }
    catch { /* Keep the selection for this session. */ }
  }

  setBackgroundAnimation(enabled: boolean): void {
    this.backgroundAnimationEnabled = enabled;
    this.applyBackgroundAnimation();
    try { this.document.defaultView?.localStorage.setItem(this.animationStorageKey, enabled ? 'on' : 'off'); }
    catch { /* Keep the selection for this session. */ }
  }

  private apply(): void {
    this.document.documentElement.setAttribute('data-theme', this.theme);
  }

  private applyBackgroundAnimation(): void {
    this.document.documentElement.toggleAttribute('data-background-animation-disabled', !this.backgroundAnimationEnabled);
  }
}
