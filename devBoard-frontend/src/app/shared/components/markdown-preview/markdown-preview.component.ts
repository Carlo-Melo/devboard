import { ChangeDetectionStrategy, Component, Input, ViewEncapsulation } from '@angular/core';
import MarkdownIt from 'markdown-it';

const markdown = new MarkdownIt({ html: false, breaks: true, linkify: true });

@Component({
  selector: 'app-markdown-preview',
  standalone: true,
  template: '<div [innerHTML]="html"></div>',
  styleUrl: './markdown-preview.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  encapsulation: ViewEncapsulation.None
})
export class MarkdownPreviewComponent {
  html = '';

  @Input({ required: true })
  set source(value: string) {
    this.html = markdown.render(value);
  }
}
