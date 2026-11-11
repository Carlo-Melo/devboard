import { fakeAsync, TestBed, tick } from '@angular/core/testing';
import { BoardService } from '../../../core/services/board.service';
import { ActivatedRoute, provideRouter, Router } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { ProjectDetailComponent } from './project-detail.component';
import { ProjectService } from '../../../core/services/project.service';
import { ProjectResponse } from '../../../core/models/project.models';
import { ApiError } from '../../../core/models/api-error.model';
import { GithubService } from '../../../core/services/github.service';
import { GithubRepoResponse, GithubSettingsResponse } from '../../../core/models/github.models';

describe('ProjectDetailComponent', () => {
  let projectServiceSpy: jasmine.SpyObj<ProjectService>;
  let boardServiceSpy: jasmine.SpyObj<BoardService>;
  let githubServiceSpy: jasmine.SpyObj<GithubService>;

  const owner = { id: 1, username: 'joao_dev', email: 'joao@example.com', authProvider: 'TRADITIONAL' as const, githubConnected: false };

  function projectResponse(overrides: Partial<ProjectResponse> = {}): ProjectResponse {
    return {
      id: 1,
      name: 'Projeto X',
      owner,
      currentUserRole: 'ADMIN',
      currentUserOwner: true,
      archived: false,
      members: [],
      boards: [{ id: 1, name: 'Main Board', defaultBoard: true, githubLinked: false }],
      createdAt: new Date().toISOString(),
      updatedAt: new Date().toISOString(),
      ...overrides
    };
  }

  beforeEach(async () => {
    projectServiceSpy = jasmine.createSpyObj('ProjectService', ['getById', 'archive']);
    boardServiceSpy = jasmine.createSpyObj('BoardService', ['create', 'getById', 'update', 'archive', 'restore', 'listArchived']);
    githubServiceSpy = jasmine.createSpyObj('GithubService', ['availableRepositories', 'link']);

    await TestBed.configureTestingModule({
      imports: [ProjectDetailComponent],
      providers: [
        { provide: BoardService, useValue: boardServiceSpy },
        { provide: ProjectService, useValue: projectServiceSpy },
        { provide: GithubService, useValue: githubServiceSpy },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: { get: () => '1' } } } },
        provideRouter([])
      ]
    }).compileComponents();
  });

  function createComponent() {
    const fixture = TestBed.createComponent(ProjectDetailComponent);
    fixture.detectChanges();
    return fixture;
  }

  it('should load the project on init', () => {
    projectServiceSpy.getById.and.returnValue(of(projectResponse()));

    const fixture = createComponent();

    expect(fixture.componentInstance.project?.name).toBe('Projeto X');
    expect(fixture.componentInstance.isLoading).toBeFalse();
  });

  it('opens the board editor with current details and saves without leaving the project', () => {
    projectServiceSpy.getById.and.returnValue(of(projectResponse()));
    const board = { id: 1, name: 'Main Board', description: 'Descrição existente', defaultBoard: true } as any;
    boardServiceSpy.getById.and.returnValue(of(board));
    boardServiceSpy.update.and.returnValue(of({ ...board, name: 'Novo nome' }));
    const fixture = createComponent();
    fixture.nativeElement.querySelector('.board-edit').click(); fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="dialog"] h2').textContent).toContain('Editar board');
    expect(fixture.componentInstance.boardForm.getRawValue()).toEqual({ name: 'Main Board', description: 'Descrição existente' });
    fixture.componentInstance.boardForm.controls.name.setValue('Novo nome');
    fixture.nativeElement.querySelector('.board-create-form').dispatchEvent(new Event('submit')); fixture.detectChanges();
    expect(boardServiceSpy.update).toHaveBeenCalledOnceWith(1, { name: 'Novo nome', description: 'Descrição existente' });
    expect(fixture.componentInstance.project?.boards[0].name).toBe('Novo nome');
    expect(fixture.nativeElement.querySelector('[role="dialog"]')).toBeNull();
  });

  it('keeps the editor open when saving fails', () => {
    projectServiceSpy.getById.and.returnValue(of(projectResponse()));
    boardServiceSpy.getById.and.returnValue(of({ id: 1, name: 'Main Board', description: '' } as any));
    boardServiceSpy.update.and.returnValue(throwError(() => ({ status: 409, message: 'Nome já utilizado' })));
    const fixture = createComponent();
    fixture.nativeElement.querySelector('.board-edit').click(); fixture.detectChanges();
    fixture.nativeElement.querySelector('.board-create-form').dispatchEvent(new Event('submit')); fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="dialog"] [role="alert"]').textContent).toContain('Nome já utilizado');
  });

  it('should show a not-found message on 404', () => {
    const apiError: ApiError = { status: 404, message: 'Projeto não encontrado' };
    projectServiceSpy.getById.and.returnValue(throwError(() => apiError));

    const fixture = createComponent();

    expect(fixture.componentInstance.errorMessage).toBe('Projeto não encontrado.');
  });

  it('should expose canEdit only for ADMIN role', () => {
    projectServiceSpy.getById.and.returnValue(of(projectResponse({ currentUserRole: 'VIEWER', currentUserOwner: false })));

    const fixture = createComponent();

    expect(fixture.componentInstance.canEdit).toBeFalse();
  });

  it('should expose isOwner from currentUserOwner', () => {
    projectServiceSpy.getById.and.returnValue(of(projectResponse({ currentUserRole: 'ADMIN', currentUserOwner: false })));

    const fixture = createComponent();

    expect(fixture.componentInstance.isOwner).toBeFalse();
  });

  it('should render the member management action with the secondary button style', () => {
    projectServiceSpy.getById.and.returnValue(of(projectResponse()));

    const fixture = createComponent();
    const manageLink = fixture.nativeElement.querySelector('a[href="/projects/1/members"]');

    expect(manageLink).not.toBeNull();
    expect(manageLink.classList).toContain('btn-secondary');
    expect(manageLink.textContent).toContain('Gerenciar membros');
  });

  it('opens the board form in a dialog and closes it with Escape', () => {
    projectServiceSpy.getById.and.returnValue(of(projectResponse()));
    const fixture = createComponent();
    expect(fixture.nativeElement.querySelector('.card .board-create-form')).toBeNull();
    fixture.nativeElement.querySelector('.detail-actions .create-board-trigger').click(); fixture.detectChanges();
    const dialog: HTMLElement = fixture.nativeElement.querySelector('[role="dialog"]');
    expect(dialog.getAttribute('aria-modal')).toBe('true');
    expect(dialog.querySelector('#board-name')).not.toBeNull();
    dialog.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true })); fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="dialog"]')).toBeNull();
  });

  it('creates a board from the dialog and navigates to it', () => {
    projectServiceSpy.getById.and.returnValue(of(projectResponse()));
    boardServiceSpy.create.and.returnValue(of({ id: 12 } as any));
    const navigate = spyOn(TestBed.inject(Router), 'navigate');
    const fixture = createComponent();
    fixture.nativeElement.querySelector('.create-board-trigger').click(); fixture.detectChanges();
    fixture.componentInstance.boardForm.setValue({ name: 'Backend', description: 'API' });
    fixture.nativeElement.querySelector('.board-create-form').dispatchEvent(new Event('submit')); fixture.detectChanges();
    expect(boardServiceSpy.create).toHaveBeenCalledOnceWith(1, { name: 'Backend', description: 'API' });
    expect(navigate).toHaveBeenCalledWith(['/boards', 12]);
  });

  it('keeps the dialog and entered data when board creation fails', () => {
    projectServiceSpy.getById.and.returnValue(of(projectResponse()));
    boardServiceSpy.create.and.returnValue(throwError(() => ({ status: 409, message: 'Nome já utilizado' })));
    const fixture = createComponent();
    fixture.nativeElement.querySelector('.create-board-trigger').click(); fixture.detectChanges();
    fixture.componentInstance.boardForm.setValue({ name: 'Backend', description: '' });
    fixture.nativeElement.querySelector('.board-create-form').dispatchEvent(new Event('submit')); fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="dialog"] [role="alert"]').textContent).toContain('Nome já utilizado');
    expect(fixture.componentInstance.boardForm.controls.name.value).toBe('Backend');
  });

  it('should archive and navigate to the project list when confirmed', () => {
    projectServiceSpy.getById.and.returnValue(of(projectResponse()));
    projectServiceSpy.archive.and.returnValue(of(void 0));
    spyOn(window, 'confirm').and.returnValue(true);

    const router = TestBed.inject(Router);
    const navigateSpy = spyOn(router, 'navigateByUrl');

    const fixture = createComponent();
    fixture.componentInstance.archive();

    expect(projectServiceSpy.archive).toHaveBeenCalledWith(1);
    expect(navigateSpy).toHaveBeenCalledWith('/projects/list');
  });

  it('should not archive when the confirmation is dismissed', () => {
    projectServiceSpy.getById.and.returnValue(of(projectResponse()));
    spyOn(window, 'confirm').and.returnValue(false);

    const fixture = createComponent();
    fixture.componentInstance.archive();

    expect(projectServiceSpy.archive).not.toHaveBeenCalled();
  });

  const backend = { id: 2, name: 'Backend', defaultBoard: false, githubLinked: true };
  const archived = { ...backend, projectId: 1, archived: true, githubRepoId: 10, githubReauthRequired: false, watchedBranches: [], defaultBaseBranch: 'main', columns: [], createdAt: '', updatedAt: '' };
  it('protects Main Board and asks before archiving Backend', () => {
    projectServiceSpy.getById.and.returnValue(of(projectResponse({ boards: [projectResponse().boards[0], backend] })));
    boardServiceSpy.archive.and.returnValue(of(undefined));
    const confirmation = spyOn(window, 'confirm').and.returnValue(false);
    const fixture = createComponent();
    expect(fixture.nativeElement.querySelectorAll('.board-archive').length).toBe(1);
    fixture.componentInstance.archiveBoard(backend); expect(boardServiceSpy.archive).not.toHaveBeenCalled();
    confirmation.and.returnValue(true); fixture.componentInstance.archiveBoard(backend); fixture.detectChanges();
    expect(boardServiceSpy.archive).toHaveBeenCalledOnceWith(2);
    expect(fixture.componentInstance.project?.boards.map(board => board.name)).toEqual(['Main Board']);
    expect(fixture.nativeElement.querySelector('[role="status"]').textContent).toContain('preservadas');
    expect(projectServiceSpy.archive).not.toHaveBeenCalled();
  });

  it('hides board lifecycle controls from developer and viewer', () => {
    projectServiceSpy.getById.and.returnValue(of(projectResponse({ currentUserRole: 'DEVELOPER', currentUserOwner: false, boards: [backend] })));
    const fixture = createComponent();
    expect(fixture.nativeElement.querySelector('.board-archive')).toBeNull();
    expect(fixture.nativeElement.querySelector('.archived-toggle')).toBeNull();
    expect(fixture.nativeElement.querySelector('.board-github')).toBeNull();
    expect(fixture.nativeElement.querySelector('.create-board-trigger')).toBeNull();
    fixture.componentInstance.archiveBoard(backend); fixture.componentInstance.toggleArchivedBoards();
    expect(boardServiceSpy.archive).not.toHaveBeenCalled(); expect(boardServiceSpy.listArchived).not.toHaveBeenCalled();
  });

  it('links a selected repository to the chosen board from project details', () => {
    const repo: GithubRepoResponse = { id: 22, fullName: 'org/app', url: 'https://github.com/org/app', defaultBranch: 'develop', linked: false, privateRepository: false };
    projectServiceSpy.getById.and.returnValue(of(projectResponse()));
    githubServiceSpy.availableRepositories.and.returnValue(of({ content: [repo], page: 0, size: 20, totalElements: 1, totalPages: 1, first: true, last: true }));
    githubServiceSpy.link.and.returnValue(of({} as GithubSettingsResponse));
    const fixture = createComponent();
    fixture.nativeElement.querySelector('.board-github').click(); fixture.detectChanges();
    expect(githubServiceSpy.availableRepositories).toHaveBeenCalledOnceWith('', 0, 20);
    fixture.nativeElement.querySelector('.repository-trigger').click(); fixture.detectChanges();
    fixture.nativeElement.querySelector('.repository-option').click(); fixture.detectChanges();
    fixture.nativeElement.querySelector('.repository-link form').dispatchEvent(new Event('submit')); fixture.detectChanges();
    expect(githubServiceSpy.link).toHaveBeenCalledOnceWith(1, 22, 'develop', []);
    expect(fixture.componentInstance.project!.boards[0].githubLinked).toBeTrue();
    expect(fixture.nativeElement.textContent).toContain('org/app vinculado');
    expect(fixture.nativeElement.querySelector('.board-github')).toBeNull();
  });

  it('shows a repository conflict and retains the board without a link', () => {
    const repo: GithubRepoResponse = { id: 22, fullName: 'org/app', url: '', defaultBranch: 'main', linked: false, privateRepository: false };
    projectServiceSpy.getById.and.returnValue(of(projectResponse()));
    githubServiceSpy.availableRepositories.and.returnValue(of({ content: [repo], page: 0, size: 20, totalElements: 1, totalPages: 1, first: true, last: true }));
    githubServiceSpy.link.and.returnValue(throwError(() => ({ status: 409, message: 'Repositório já vinculado' })));
    const fixture = createComponent();
    fixture.nativeElement.querySelector('.board-github').click();
    fixture.detectChanges(); fixture.nativeElement.querySelector('.repository-trigger').click(); fixture.detectChanges();
    fixture.nativeElement.querySelector('.repository-option').click();
    fixture.componentInstance.linkRepository(fixture.componentInstance.project!.boards[0]); fixture.detectChanges();
    expect(fixture.componentInstance.project!.boards[0].githubLinked).toBeFalse();
    expect(fixture.nativeElement.querySelector('.repository-link [role="alert"]').textContent).toContain('já vinculado');
  });

  it('searches inside the selector and ignores an older response', fakeAsync(() => {
    const oldResults = new Subject<any>();
    const repo: GithubRepoResponse = { id: 22, fullName: 'org/devboard', url: '', defaultBranch: 'main', linked: false, privateRepository: false };
    const page = { content: [repo], page: 0, size: 20, totalElements: 1, totalPages: 1, first: true, last: true };
    projectServiceSpy.getById.and.returnValue(of(projectResponse()));
    githubServiceSpy.availableRepositories.and.returnValues(oldResults, of(page));
    const fixture = createComponent();
    document.body.appendChild(fixture.nativeElement);
    fixture.nativeElement.querySelector('.board-github').click(); fixture.detectChanges();
    fixture.nativeElement.querySelector('.repository-trigger').click(); fixture.detectChanges();
    const input: HTMLInputElement = fixture.nativeElement.querySelector('.repository-menu input');
    expect(document.activeElement).toBe(input);
    input.value = 'devboard'; input.dispatchEvent(new Event('input')); tick(300); fixture.detectChanges();
    expect(githubServiceSpy.availableRepositories).toHaveBeenCalledWith('devboard', 0, 20);
    oldResults.next({ ...page, content: [] }); fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.repository-option').textContent).toContain('org/devboard');
    input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true })); fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.repository-menu')).toBeNull();
    expect(document.activeElement).toBe(fixture.nativeElement.querySelector('.repository-trigger'));
    fixture.nativeElement.remove();
  }));

  it('loads archived boards and restores them without navigating to tasks', () => {
    projectServiceSpy.getById.and.returnValue(of(projectResponse()));
    boardServiceSpy.listArchived.and.returnValues(of({ content: [archived], page: 0, size: 20, totalElements: 1, totalPages: 1, first: true, last: true }), of({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0, first: true, last: true }));
    boardServiceSpy.restore.and.returnValue(of({ ...archived, archived: false }));
    const fixture = createComponent(); fixture.componentInstance.toggleArchivedBoards(); fixture.detectChanges();
    expect(boardServiceSpy.listArchived).toHaveBeenCalledWith(1, 0);
    expect(fixture.nativeElement.querySelector('#archived-boards a')).toBeNull();
    fixture.nativeElement.querySelector('.board-restore').click(); fixture.detectChanges();
    expect(boardServiceSpy.restore).toHaveBeenCalledOnceWith(2);
    expect(fixture.componentInstance.project?.boards.map(board => board.id)).toContain(2);
    expect(fixture.componentInstance.archivedBoards).toEqual([]);
  });

  it('keeps the archived board visible and explains a repository conflict', () => {
    projectServiceSpy.getById.and.returnValue(of(projectResponse()));
    boardServiceSpy.restore.and.returnValue(throwError(() => ({ status: 409, message: 'Repositório já vinculado a outro board ativo.' })));
    const fixture = createComponent(); fixture.componentInstance.archivedBoards = [archived];
    fixture.componentInstance.restoreBoard(archived); fixture.detectChanges();
    expect(fixture.componentInstance.archivedBoards).toEqual([archived]);
    expect(fixture.componentInstance.boardBusyId).toBeNull();
    expect(fixture.nativeElement.querySelector('[role="alert"]').textContent).toContain('outro board ativo');
  });
});
