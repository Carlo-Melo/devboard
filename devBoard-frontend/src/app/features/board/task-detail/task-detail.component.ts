import { Component, OnInit } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { finalize, switchMap } from 'rxjs';
import { TaskService } from '../../../core/services/task.service';
import { ProjectService } from '../../../core/services/project.service';
import { AuthService } from '../../../core/services/auth.service';
import { GithubService } from '../../../core/services/github.service';
import { ActivityResponse, CommentResponse, TaskPriority, TaskResponse, TaskType } from '../../../core/models/task.models';
import { ProjectRole } from '../../../core/models/project.models';
import { UserResponse } from '../../../core/models/auth.models';
import { ApiError } from '../../../core/models/api-error.model';
import { PRIORITY_LABELS, PRIORITY_PILL_CLASSES, TYPE_LABELS } from '../../../shared/constants/task-labels';
import { MarkdownPreviewComponent } from '../../../shared/components/markdown-preview/markdown-preview.component';

interface TaskEditForm {
  title: string;
  description: string;
  type: TaskType;
  priority: TaskPriority;
  assigneeId: number | null;
  collaboratorIds: number[];
  dueDate: string;
  estimate: number | null;
}

@Component({
  selector: 'app-task-detail',
  standalone: true,
  imports: [CommonModule, RouterLink, FormsModule, MarkdownPreviewComponent],
  templateUrl: './task-detail.component.html',
  styleUrl: './task-detail.component.scss'
})
export class TaskDetailComponent implements OnInit {

  task: TaskResponse | null = null;
  isLoading = true;
  errorMessage: string | null = null;

  projectUsers: UserResponse[] = [];
  currentUserId: number | null = null;
  currentRole: ProjectRole = 'VIEWER';

  isSaving = false;
  editForm: TaskEditForm = this.emptyForm();
  isPreviewingDescription = false;
  isImportingMarkdown = false;
  markdownError: string | null = null;

  isRefreshingIssue = false;
  issueError: string | null = null;

  readonly priorities: TaskPriority[] = ['LOW', 'MEDIUM', 'HIGH', 'URGENT'];
  readonly maxEstimate = 2_147_483_647;

  newCommentContent = '';
  isSubmittingComment = false;

  editingCommentId: number | null = null;
  editingCommentContent = '';

  isArchiving = false;

  private taskId!: number;

  constructor(
    private taskService: TaskService,
    private projectService: ProjectService,
    private authService: AuthService,
    private github: GithubService,
    private route: ActivatedRoute,
    private router: Router
  ) {}

  ngOnInit(): void {
    this.taskId = Number(this.route.snapshot.paramMap.get('id'));
    this.load();

    this.authService.getMe().subscribe({
      next: (user) => (this.currentUserId = user.id),
      error: () => undefined
    });
  }

  load(): void {
    this.isLoading = true;
    this.errorMessage = null;

    this.taskService.getById(this.taskId).subscribe({
      next: (task) => {
        this.task = task;
        this.resetEditForm();
        this.isLoading = false;
        this.projectService.getById(task.projectId).subscribe({
          next: (project) => {
            this.projectUsers = [project.owner, ...project.members.map(member => member.user)]
              .filter((user, index, users) => !!user && users.findIndex(candidate => candidate?.id === user.id) === index);
            this.currentRole = project.currentUserRole;
          },
          error: () => undefined
        });
      },
      error: (err: ApiError) => {
        this.errorMessage = err.status === 404
          ? 'Tarefa não encontrada.'
          : err.status === 409 ? err.message : 'Não foi possível carregar a tarefa.';
        this.isLoading = false;
      }
    });
  }

  get canRetryIssue(): boolean {
    return !!this.task && this.task.githubIssueCreationStatus === 'FAILED' &&
      (this.currentRole === 'ADMIN' || (this.currentRole === 'DEVELOPER' &&
        (this.task.creator.id === this.currentUserId || this.task.assignee?.id === this.currentUserId)));
  }

  get canEdit(): boolean {
    return !!this.task && !this.task.archived && (this.currentRole === 'ADMIN' ||
      (this.currentRole === 'DEVELOPER' && (this.task.creator.id === this.currentUserId ||
        this.task.assignee?.id === this.currentUserId)));
  }

  refreshIssue(retry = false): void {
    if (!this.task || this.isRefreshingIssue || (retry && !this.canRetryIssue)) {
      return;
    }

    this.issueError = null;
    this.isRefreshingIssue = true;
    const taskId = this.task.id;
    const refresh = this.taskService.getById(taskId);
    const request = retry ? this.github.createIssue(taskId).pipe(switchMap(() => refresh)) : refresh;

    request.pipe(finalize(() => (this.isRefreshingIssue = false))).subscribe({
      next: (updated) => {
        if (!this.task || this.task.id !== taskId) {
          return;
        }
        this.task = {
          ...this.task,
          githubIssueCreationStatus: updated.githubIssueCreationStatus,
          githubIssueCreationRepository: updated.githubIssueCreationRepository,
          githubIssueNumber: updated.githubIssueNumber,
          githubIssueUrl: updated.githubIssueUrl,
          githubIssueState: updated.githubIssueState
        };
      },
      error: (err: ApiError) => (this.issueError = err.message)
    });
  }

  issueStatus(status: TaskResponse['githubIssueCreationStatus']): string {
    switch (status) {
      case 'PENDING': return 'Pendente';
      case 'IN_PROGRESS': return 'Em andamento';
      case 'LINKED': return 'Vinculada';
      case 'FAILED': return 'Falhou. A tarefa continua salva no devBoard.';
      case 'CANCELLED': return 'A criação da issue foi cancelada ou não pôde ser iniciada porque a integração estava indisponível. A tarefa continua salva no devBoard.';
      case 'RECONCILIATION_REQUIRED': return 'Conciliação necessária. Verifique o repositório; não crie outra issue para esta tarefa.';
      default: return 'Não solicitada';
    }
  }

  resetEditForm(): void {
    if (!this.task) {
      return;
    }
    this.isPreviewingDescription = false;
    this.markdownError = null;
    this.editForm = {
      title: this.task.title,
      description: this.task.description ?? '',
      type: this.task.type,
      priority: this.task.priority,
      assigneeId: this.task.assignee?.id ?? null,
      collaboratorIds: this.task.collaborators.map(c => c.id),
      dueDate: this.task.dueDate ?? '',
      estimate: this.task.estimate ?? null
    };
  }

  async importMarkdown(input: HTMLInputElement): Promise<void> {
    const file = input.files?.[0];
    input.value = '';
    if (!file || this.isImportingMarkdown) {
      return;
    }

    this.markdownError = null;
    if (!file.name.toLowerCase().endsWith('.md')) {
      this.markdownError = 'Selecione um arquivo .md.';
      return;
    }

    const draft = this.editForm;
    this.isImportingMarkdown = true;
    try {
      const source = await file.text();
      if (this.editForm === draft && source.trim()) {
        draft.description = draft.description.trim()
          ? draft.description + '\n\n' + source
          : source;
        this.isPreviewingDescription = false;
      }
    } catch {
      if (this.editForm === draft) {
        this.markdownError = 'Não foi possível ler o arquivo Markdown.';
      }
    } finally {
      this.isImportingMarkdown = false;
    }
  }

  get hasValidEstimate(): boolean {
    const estimate = this.editForm.estimate;
    return estimate === null || (Number.isInteger(estimate) && estimate >= 0 && estimate <= this.maxEstimate);
  }

  adjustEstimate(step: number): void {
    this.editForm.estimate = Math.max(0, Math.min(this.maxEstimate, (this.editForm.estimate ?? 0) + step));
  }

  toggleCollaborator(userId: number): void {
    const index = this.editForm.collaboratorIds.indexOf(userId);
    if (index === -1) {
      this.editForm.collaboratorIds.push(userId);
    } else {
      this.editForm.collaboratorIds.splice(index, 1);
    }
  }

  saveEdit(): void {
    if (!this.task || !this.canEdit || this.isSaving || this.isImportingMarkdown ||
        !this.hasValidEstimate || this.editForm.title.trim().length < 3) {
      return;
    }

    this.isSaving = true;
    this.taskService.update(this.taskId, {
      title: this.editForm.title.trim(),
      description: this.editForm.description || undefined,
      type: this.editForm.type,
      priority: this.editForm.priority,
      assigneeId: this.editForm.assigneeId ?? undefined,
      collaboratorIds: this.editForm.collaboratorIds,
      dueDate: this.editForm.dueDate || undefined,
      estimate: this.editForm.estimate ?? undefined
    }).subscribe({
      next: (task) => {
        this.task = task;
        this.isSaving = false;
        this.resetEditForm();
      },
      error: (err: ApiError) => {
        this.isSaving = false;
        this.errorMessage = err.message;
      }
    });
  }

  archive(): void {
    if (!this.task) {
      return;
    }
    if (!confirm(`Arquivar a tarefa "${this.task.title}"? O histórico será preservado.`)) {
      return;
    }

    this.isArchiving = true;
    const boardId = this.task.boardId;
    this.taskService.archive(this.taskId).subscribe({
      next: () => this.router.navigate(['/boards', boardId]),
      error: (err: ApiError) => {
        this.isArchiving = false;
        this.errorMessage = err.message;
      }
    });
  }

  addComment(): void {
    const content = this.newCommentContent.trim();
    if (!content || this.isSubmittingComment || !this.task) {
      return;
    }

    this.isSubmittingComment = true;
    this.taskService.createComment(this.taskId, { content }).subscribe({
      next: (comment) => {
        this.task!.comments.push(comment);
        this.newCommentContent = '';
        this.isSubmittingComment = false;
      },
      error: (err: ApiError) => {
        this.isSubmittingComment = false;
        this.errorMessage = err.message;
      }
    });
  }

  isMine(comment: CommentResponse): boolean {
    return comment.author.id === this.currentUserId;
  }

  startEditComment(comment: CommentResponse): void {
    this.editingCommentId = comment.id;
    this.editingCommentContent = comment.content;
  }

  cancelEditComment(): void {
    this.editingCommentId = null;
  }

  saveEditComment(comment: CommentResponse): void {
    const content = this.editingCommentContent.trim();
    if (!content) {
      return;
    }

    this.taskService.updateComment(comment.id, { content }).subscribe({
      next: (updated) => {
        const index = this.task!.comments.findIndex(c => c.id === comment.id);
        if (index !== -1) {
          this.task!.comments[index] = updated;
        }
        this.editingCommentId = null;
      },
      error: (err: ApiError) => (this.errorMessage = err.message)
    });
  }

  deleteComment(comment: CommentResponse): void {
    if (!confirm('Excluir este comentário?')) {
      return;
    }

    this.taskService.deleteComment(comment.id).subscribe({
      next: () => {
        this.task!.comments = this.task!.comments.filter(c => c.id !== comment.id);
      },
      error: (err: ApiError) => (this.errorMessage = err.message)
    });
  }

  commitDetails(activity: ActivityResponse): { hash: string; message: string; author: string; url: string | null } | null {
    if (activity.type !== 'COMMIT_RECEIVED' || !activity.metadata) return null;
    try {
      const data = JSON.parse(activity.metadata);
      if (typeof data.hash !== 'string' || typeof data.message !== 'string' || typeof data.author !== 'string') return null;
      let url: string | null = null;
      try {
        const parsed = new URL(data.url);
        if (parsed.protocol === 'https:' && parsed.hostname === 'github.com') url = parsed.href;
      } catch { /* Metadados antigos podem não ter link. */ }
      return { hash: data.hash.slice(0, 7), message: data.message, author: data.author, url };
    } catch { return null; }
  }

  activityDescription(activity: ActivityResponse): string {
    return activity.author
      ? `${activity.author.username} — ${activity.description}`
      : activity.description;
  }

  priorityLabel(priority: TaskPriority): string {
    return PRIORITY_LABELS[priority];
  }

  priorityClass(priority: TaskPriority): string {
    return PRIORITY_PILL_CLASSES[priority];
  }

  typeLabel(type: TaskType): string {
    return TYPE_LABELS[type];
  }

  initials(name: string): string {
    return name.slice(0, 2).toUpperCase();
  }

  private emptyForm(): TaskEditForm {
    return {
      title: '',
      description: '',
      type: 'OTHER',
      priority: 'MEDIUM',
      assigneeId: null,
      collaboratorIds: [],
      dueDate: '',
      estimate: null
    };
  }
}
