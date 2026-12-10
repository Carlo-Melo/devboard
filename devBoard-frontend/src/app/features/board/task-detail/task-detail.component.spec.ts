import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter, Router } from '@angular/router';
import { of, throwError } from 'rxjs';
import { TaskDetailComponent } from './task-detail.component';
import { TaskService } from '../../../core/services/task.service';
import { ProjectService } from '../../../core/services/project.service';
import { AuthService } from '../../../core/services/auth.service';
import { GithubService } from '../../../core/services/github.service';
import { TaskResponse } from '../../../core/models/task.models';
import { ApiError } from '../../../core/models/api-error.model';

describe('TaskDetailComponent', () => {
  let taskServiceSpy: jasmine.SpyObj<TaskService>;
  let projectServiceSpy: jasmine.SpyObj<ProjectService>;
  let authServiceSpy: jasmine.SpyObj<AuthService>;
  let router: Router;

  const author = { id: 9, username: 'maria_dev', email: 'maria@example.com', authProvider: 'TRADITIONAL' as const, githubConnected: false };
  const currentUser = { id: 1, username: 'joao_dev', email: 'joao@example.com', authProvider: 'TRADITIONAL' as const, githubConnected: false };

  function taskResponse(overrides: Partial<TaskResponse> = {}): TaskResponse {
    return {
      id: 42,
      projectId: 7,
      boardId: 3,
      columnId: 1,
      columnName: 'Backlog',
      title: 'Implementar login',
      position: 0,
      type: 'DEV',
      priority: 'MEDIUM',
      collaborators: [],
      creator: author,
      archived: false,
      createdAt: new Date().toISOString(),
      updatedAt: new Date().toISOString(),
      comments: [],
      activities: [],
      labels: [],
      githubIssueCreationStatus: 'NOT_REQUESTED',
      ...overrides
    };
  }

  beforeEach(async () => {
    taskServiceSpy = jasmine.createSpyObj('TaskService', [
      'getById', 'update', 'archive', 'createComment', 'updateComment', 'deleteComment', 'listAttachments'
    ]);
    taskServiceSpy.listAttachments.and.returnValue(of([]));
    projectServiceSpy = jasmine.createSpyObj('ProjectService', ['getById']);
    authServiceSpy = jasmine.createSpyObj('AuthService', ['getMe']);
    authServiceSpy.getMe.and.returnValue(of(currentUser));
    projectServiceSpy.getById.and.returnValue(of({ owner: currentUser, members: [], currentUserRole: 'ADMIN' } as any));

    await TestBed.configureTestingModule({
      imports: [TaskDetailComponent],
      providers: [
        { provide: TaskService, useValue: taskServiceSpy },
        { provide: ProjectService, useValue: projectServiceSpy },
        { provide: AuthService, useValue: authServiceSpy },
        { provide: GithubService, useValue: jasmine.createSpyObj('GithubService', ['createIssue']) },
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: { get: () => '42' } } } }
      ]
    }).compileComponents();

    router = TestBed.inject(Router);
  });

  function createComponent() {
    const fixture = TestBed.createComponent(TaskDetailComponent);
    fixture.detectChanges();
    return fixture;
  }

  it('should load the task on init', () => {
    taskServiceSpy.getById.and.returnValue(of(taskResponse()));

    const fixture = createComponent();

    expect(fixture.componentInstance.task?.title).toBe('Implementar login');
    expect(fixture.componentInstance.isLoading).toBeFalse();
    expect(fixture.componentInstance.currentUserId).toBe(1);
  });
  it('exibe issue confirmada com número e estado', () => {
    taskServiceSpy.getById.and.returnValue(of(taskResponse({ githubIssueCreationStatus: 'LINKED', githubIssueNumber: 73, githubIssueState: 'OPEN', githubIssueUrl: 'https://github.com/org/repo/issues/73' })));
    const fixture = createComponent();
    expect(fixture.nativeElement.textContent).toContain('Issue #73');
    expect(fixture.nativeElement.textContent).toContain('Aberta');
  });
  it('não oferece repetição cega quando a criação exige conciliação', () => {
    taskServiceSpy.getById.and.returnValue(of(taskResponse({ githubIssueCreationStatus: 'RECONCILIATION_REQUIRED' })));
    const fixture = createComponent();
    expect(fixture.nativeElement.textContent).toContain('Conciliação necessária');
    expect(fixture.nativeElement.textContent).not.toContain('Tentar novamente');
  });

  it('atualiza a issue sem sobrescrever o rascunho da descrição', () => {
    taskServiceSpy.getById.and.returnValue(of(taskResponse({ description: 'Descrição salva' })));
    const fixture = createComponent();
    fixture.componentInstance.editForm.description = '## Rascunho';
    taskServiceSpy.getById.and.returnValue(of(taskResponse({ githubIssueCreationStatus: 'LINKED' })));

    fixture.componentInstance.refreshIssue();

    expect(fixture.componentInstance.editForm.description).toBe('## Rascunho');
    expect(fixture.componentInstance.task?.githubIssueCreationStatus).toBe('LINKED');
  });

  it('abre a prévia por padrão e permite alternar para o Markdown puro', () => {
    const markdown = '## Plano\n\n- **Primeiro passo**';
    taskServiceSpy.getById.and.returnValue(of(taskResponse({ description: markdown })));
    const fixture = createComponent();
    const page: HTMLElement = fixture.nativeElement;
    const toggle = page.querySelector<HTMLButtonElement>('.markdown-toggle')!;
    const textarea = page.querySelector<HTMLTextAreaElement>('#description')!;

    expect(toggle.getAttribute('aria-pressed')).toBe('true');
    expect(textarea.hidden).toBeTrue();
    expect(page.querySelector('.description-preview h2')?.textContent).toBe('Plano');
    expect(page.querySelector('.description-preview li strong')?.textContent).toBe('Primeiro passo');

    toggle.click();
    fixture.detectChanges();
    expect(toggle.getAttribute('aria-pressed')).toBe('false');
    expect(textarea.hidden).toBeFalse();
    expect(fixture.componentInstance.editForm.description).toBe(markdown);

    toggle.click();
    fixture.detectChanges();
    expect(page.querySelector('.description-preview h2')?.textContent).toBe('Plano');
  });

  it('mostra as ações da tarefa antes da descrição e os anexos antes do texto', () => {
    taskServiceSpy.getById.and.returnValue(of(taskResponse({ description: '## Plano' })));
    taskServiceSpy.listAttachments.and.returnValue(of([
      { id: 3, filename: 'relatório.pdf', sizeBytes: 2048, createdAt: '2026-01-01T00:00:00Z' }
    ]));
    const page: HTMLElement = createComponent().nativeElement;
    const actions = page.querySelector('.task-edit-form .form-actions')!;
    const attachments = page.querySelector('.task-attachments')!;
    const preview = page.querySelector('.description-preview')!;

    expect(attachments.textContent).toContain('relatório.pdf');
    expect(actions.compareDocumentPosition(attachments) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(attachments.compareDocumentPosition(preview) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
  });

  it('shows commit details and a safe GitHub link in the history', () => {
    taskServiceSpy.getById.and.returnValue(of(taskResponse({ activities: [{
      id: 1, taskId: 42, type: 'COMMIT_RECEIVED', description: 'Commit recebido', createdAt: new Date().toISOString(),
      metadata: JSON.stringify({ hash: 'abcdef123456', message: 'Implementa tela', author: 'Maria', url: 'https://github.com/org/repo/commit/abcdef' })
    }] })));
    const fixture = createComponent();
    const content: HTMLElement = fixture.nativeElement;
    expect(content.textContent).toContain('abcdef1');
    expect(content.textContent).toContain('Implementa tela');
    expect(content.textContent).toContain('Maria');
    expect(content.querySelector('a[href="https://github.com/org/repo/commit/abcdef"]')).not.toBeNull();
    expect(fixture.componentInstance.commitDetails({ type: 'COMMIT_RECEIVED', metadata: '{' } as any)).toBeNull();
    expect(fixture.componentInstance.commitDetails({ type: 'COMMIT_RECEIVED', metadata: JSON.stringify({ hash: 'abc', message: 'm', author: 'a', url: 'javascript:alert(1)' }) } as any)?.url).toBeNull();
  });

  it('should show a not-found message on 404', () => {
    const apiError: ApiError = { status: 404, message: 'Tarefa não encontrada' };
    taskServiceSpy.getById.and.returnValue(throwError(() => apiError));

    const fixture = createComponent();

    expect(fixture.componentInstance.errorMessage).toBe('Tarefa não encontrada.');
  });

  it('should identify comments authored by the current user', () => {
    taskServiceSpy.getById.and.returnValue(of(taskResponse()));
    const fixture = createComponent();

    expect(fixture.componentInstance.isMine({ author: currentUser } as any)).toBeTrue();
    expect(fixture.componentInstance.isMine({ author } as any)).toBeFalse();
  });

  it('should append a new comment and clear the input', () => {
    taskServiceSpy.getById.and.returnValue(of(taskResponse()));
    const fixture = createComponent();
    const newComment = { id: 5, taskId: 42, author: currentUser, content: 'Feito', edited: false, createdAt: '', updatedAt: '' };
    taskServiceSpy.createComment.and.returnValue(of(newComment));

    fixture.componentInstance.newCommentContent = 'Feito';
    fixture.componentInstance.addComment();

    expect(fixture.componentInstance.task?.comments).toContain(newComment);
    expect(fixture.componentInstance.newCommentContent).toBe('');
  });

  it('exibe os campos imediatamente e permite atribuir a tarefa ao dono', () => {
    taskServiceSpy.getById.and.returnValue(of(taskResponse()));
    const fixture = createComponent();
    expect(fixture.nativeElement.querySelector('#title')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('#assignee').textContent).toContain('joao_dev');
    fixture.componentInstance.editForm.title = 'Novo título';
    fixture.componentInstance.editForm.assigneeId = currentUser.id;
    const updated = taskResponse({ title: 'Novo título', assignee: currentUser });
    taskServiceSpy.update.and.returnValue(of(updated));

    fixture.componentInstance.saveEdit();

    expect(fixture.componentInstance.task?.title).toBe('Novo título');
    expect(taskServiceSpy.update).toHaveBeenCalledWith(42, jasmine.objectContaining({ assigneeId: currentUser.id }));
    expect(fixture.componentInstance.editForm.assigneeId).toBe(currentUser.id);
    expect(fixture.nativeElement.querySelector('#title')).not.toBeNull();
  });

  it('mantém a tarefa somente para leitura quando o usuário não pode editar', () => {
    projectServiceSpy.getById.and.returnValue(of({ owner: author, members: [], currentUserRole: 'VIEWER' } as any));
    taskServiceSpy.getById.and.returnValue(of(taskResponse()));
    const fixture = createComponent();
    expect(fixture.nativeElement.querySelector('#title')).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('Sobre esta tarefa');
  });

  it('should navigate to the board after archiving', () => {
    spyOn(window, 'confirm').and.returnValue(true);
    spyOn(router, 'navigate');
    taskServiceSpy.getById.and.returnValue(of(taskResponse()));
    const fixture = createComponent();
    taskServiceSpy.archive.and.returnValue(of(undefined));

    fixture.componentInstance.archive();

    expect(router.navigate).toHaveBeenCalledWith(['/boards', 3]);
  });
});
