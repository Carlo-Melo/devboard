import { AsyncPipe, NgIf } from '@angular/common';
import { Component, inject } from '@angular/core';
import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { BoardResponse, ColumnRole } from '../../../core/models/board.models';
import { TaskSummaryResponse } from '../../../core/models/task.models';
import { LiquidBackgroundComponent } from '../../../shared/components/liquid-background/liquid-background.component';
import { commitGuide } from './commit-guide';

export interface CommitDialogData {
  board: BoardResponse;
  task: TaskSummaryResponse;
  role: ColumnRole;
  mode: 'command' | 'prompt';
  setting: Observable<string>;
}

@Component({
  standalone: true,
  imports: [AsyncPipe, NgIf, RouterLink, LiquidBackgroundComponent],
  templateUrl: './commit-dialog.component.html',
  styleUrl: './commit-dialog.component.scss'
})
export class CommitDialogComponent {
  readonly data = inject<CommitDialogData>(DIALOG_DATA);
  readonly dialog = inject(DialogRef);
  readonly guide = commitGuide(this.data.board, this.data.task, this.data.mode);
  readonly hasDestination = this.data.board.columns.some(column => column.role === 'IN_PROGRESS');
  readonly unwatched = this.data.board.watchedBranches.length > 0 && !this.data.board.watchedBranches.includes(this.guide.branch);
  feedback = '';

  async copy(field: HTMLTextAreaElement) {
    try {
      await navigator.clipboard.writeText(field.value);
      this.feedback = 'Copiado';
    } catch {
      field.focus();
      field.select();
      this.feedback = 'Texto selecionado. Use a opção Copiar do dispositivo.';
    }
  }
}
