import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { BoardViewComponent } from './board-view.component';
import { GithubService } from '../../../core/services/github.service';
import { BoardService } from '../../../core/services/board.service';
import { TaskService } from '../../../core/services/task.service';
import { BoardResponse } from '../../../core/models/board.models';
import { ApiError } from '../../../core/models/api-error.model';

describe('BoardViewComponent', () => {
  let boardServiceSpy: jasmine.SpyObj<BoardService>;
  let taskServiceSpy: jasmine.SpyObj<TaskService>;

  function boardResponse(overrides: Partial<BoardResponse> = {}): BoardResponse {
    return {
      id: 1,
      projectId: 7,
      name: 'Main Board',
      defaultBoard: true, archived: false, watchedBranches: [], defaultBaseBranch: 'main', githubReauthRequired: false,
      columns: [
        { id: 1, name: 'Backlog', position: 0, role: 'BACKLOG', taskCount: 0, tasks: [] },
        { id: 2, name: 'To-Do', position: 1, role: 'TODO', taskCount: 3, wipLimit: 2, tasks: [] }
      ],
      createdAt: new Date().toISOString(),
      updatedAt: new Date().toISOString(),
      ...overrides
    };
  }

  beforeEach(async () => {
    boardServiceSpy = jasmine.createSpyObj('BoardService', ['getById', 'createColumn', 'updateColumn', 'deleteColumn']);
    taskServiceSpy = jasmine.createSpyObj('TaskService', ['create', 'move', 'archive']);

    await TestBed.configureTestingModule({
      imports: [BoardViewComponent],
      providers: [
        { provide: GithubService, useValue: { settings: () => of({ moveOnCommit: true }) } },
        { provide: BoardService, useValue: boardServiceSpy },
        { provide: TaskService, useValue: taskServiceSpy },
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: { get: () => '1' } } } }
      ]
    }).compileComponents();
  });

  function createComponent() {
    const fixture = TestBed.createComponent(BoardViewComponent);
    fixture.detectChanges();
    return fixture;
  }

  it('opens both generators for the selected card and copies its branch and ID', async () => {
    const board = boardResponse({ githubRepoOwner: 'equipe', githubRepoName: 'app', watchedBranches: ['work/tela-2'] });
    board.columns[0].tasks = [18, 52].map(id => ({
      id, title: 'Ajustar tela', branch: id === 52 ? 'work/tela' : undefined,
      type: 'DEV', priority: 'LOW', commentCount: 0, labels: [], position: id
    }));
    boardServiceSpy.getById.and.returnValue(of(board));
    const settings = spyOn(TestBed.inject(GithubService), 'settings').and.callThrough();
    const copy = spyOn(navigator.clipboard, 'writeText').and.resolveTo();
    const fixture = createComponent();
    const navigate = spyOn(fixture.componentInstance, 'goToTask');
    const trigger: HTMLButtonElement = fixture.nativeElement.querySelectorAll('.task-menu-trigger')[1];
    for (const action of ['Gerar comando', 'Commit com IA']) {
      trigger.click();
      fixture.detectChanges();
      const item = Array.from(document.querySelectorAll<HTMLButtonElement>('[cdkMenuItem]'))
        .find(button => button.textContent?.includes(action));
      item!.click();
      fixture.detectChanges();
      await fixture.whenStable();
      const dialog = document.querySelector<HTMLElement>('[role=dialog]')!;
      const content = dialog.querySelector('textarea')!.value;
      expect(dialog.textContent).toContain('Esta branch não é monitorada');
      expect(dialog.textContent).toContain('Falta uma coluna');
      expect(content).toContain('work/tela');
      expect(content).toContain('#52');
      expect(content).not.toContain('#18');
      dialog.querySelector<HTMLButtonElement>('.btn-primary')!.click();
      expect(copy).toHaveBeenCalledWith(content);
      await fixture.whenStable();
      fixture.detectChanges();
      expect(dialog.textContent).toContain('Copiado');
      dialog.querySelector<HTMLButtonElement>('[aria-label=Fechar]')!.click();
      fixture.detectChanges();
      expect(document.activeElement).toBe(trigger);
    }
    expect(settings).toHaveBeenCalledTimes(1);
    expect(navigate).not.toHaveBeenCalled();
    const card = trigger.closest('.task-card')!;
    card.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }));
    expect(navigate).toHaveBeenCalledWith(52);
  });

  it('keeps commit help closed until activated and dismisses it on Escape', () => {
    boardServiceSpy.getById.and.returnValue(of(boardResponse()));
    const fixture = createComponent();
    const help: HTMLButtonElement = fixture.nativeElement.querySelector('.info-trigger');
    expect(document.querySelector('.commit-help')).toBeNull();
    help.focus();
    help.click();
    fixture.detectChanges();
    expect(document.querySelector('.commit-help')?.textContent).toContain('#52');
    help.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    fixture.detectChanges();
    expect(document.querySelector('.commit-help')).toBeNull();
  });

  it('should load the board on init', () => {
    boardServiceSpy.getById.and.returnValue(of(boardResponse()));

    const fixture = createComponent();

    expect(fixture.componentInstance.board?.columns.length).toBe(2);
    expect(fixture.componentInstance.isLoading).toBeFalse();
  });

  it('synchronizes the scrollbar and pans only from empty board space', () => {
    boardServiceSpy.getById.and.returnValue(of(boardResponse()));
    const fixture = createComponent();
    const board: HTMLElement = fixture.nativeElement.querySelector('.board-columns');
    const scrollbar: HTMLElement = fixture.nativeElement.querySelector('.board-scrollbar');
    document.body.appendChild(fixture.nativeElement);
    board.style.width = '300px';
    scrollbar.hidden = false;
    scrollbar.style.width = '300px';
    (scrollbar.firstElementChild as HTMLElement).style.width = '1000px';
    spyOn(board, 'setPointerCapture');
    spyOn(board, 'hasPointerCapture').and.returnValue(false);
    board.scrollLeft = 120;
    board.dispatchEvent(new Event('scroll'));
    expect(scrollbar.scrollLeft).toBe(board.scrollLeft);

    board.dispatchEvent(new PointerEvent('pointerdown', { pointerId: 1, pointerType: 'mouse', button: 0, clientX: 200, bubbles: true }));
    expect(board.classList.contains('is-panning')).toBeTrue();
    board.dispatchEvent(new PointerEvent('pointermove', { pointerId: 1, pointerType: 'mouse', clientX: 150, bubbles: true }));
    expect(board.scrollLeft).toBe(170);
    board.dispatchEvent(new PointerEvent('pointerup', { pointerId: 1, pointerType: 'mouse', bubbles: true }));
    expect(board.classList.contains('is-panning')).toBeFalse();

    board.querySelector('button')!.dispatchEvent(new PointerEvent('pointerdown', { pointerId: 2, pointerType: 'mouse', button: 0, bubbles: true }));
    expect(board.classList.contains('is-panning')).toBeFalse();
    fixture.nativeElement.remove();
    fixture.destroy();
  });

  it('keeps five typical tasks visible in a column without internal scrolling', () => {
    const tasks = Array.from({ length: 5 }, (_, index) => ({
      id: index + 1, title: `Tarefa de desenvolvimento ${index + 1}`, type: 'DEV', priority: 'MEDIUM',
      position: index, commentCount: 2, dueDate: '2026-12-01', assignee: { id: 1, username: 'dev' }, labels: []
    })) as any;
    boardServiceSpy.getById.and.returnValue(of(boardResponse({ columns: [
      { id: 1, name: 'Backlog', position: 0, role: 'BACKLOG', taskCount: 5, tasks }
    ] })));
    const fixture = createComponent();
    document.body.appendChild(fixture.nativeElement);
    fixture.detectChanges();
    const body: HTMLElement = fixture.nativeElement.querySelector('.board-column-body');
    const cards = body.querySelectorAll('.task-card');
    expect(cards.length).toBe(5);
    expect(cards[4].getBoundingClientRect().bottom).withContext(`card=${cards[0].getBoundingClientRect().height}, body=${body.clientHeight}, column=${body.parentElement?.clientHeight}`).toBeLessThanOrEqual(body.getBoundingClientRect().bottom);
    fixture.nativeElement.remove();
  });

  it('shows archived metadata and a project link without a Kanban or task controls', () => {
    boardServiceSpy.getById.and.returnValue(of(boardResponse({ name: 'Backend', defaultBoard: false, archived: true, columns: [] })));
    const fixture = createComponent();
    expect(fixture.nativeElement.textContent).toContain('Board arquivado');
    expect(fixture.nativeElement.querySelector('a[href="/projects/7"]')).toBeTruthy();
    expect(fixture.nativeElement.querySelector('.board-filters')).toBeNull();
    expect(fixture.nativeElement.querySelector('[cdkDropList]')).toBeNull();
    expect(taskServiceSpy.create).not.toHaveBeenCalled();
  });

  it('should show a not-found message on 404', () => {
    const apiError: ApiError = { status: 404, message: 'Quadro não encontrado' };
    boardServiceSpy.getById.and.returnValue(throwError(() => apiError));

    const fixture = createComponent();

    expect(fixture.componentInstance.errorMessage).toBe('Quadro não encontrado.');
  });

  it('should flag a column as over its WIP limit', () => {
    boardServiceSpy.getById.and.returnValue(of(boardResponse()));
    const fixture = createComponent();

    expect(fixture.componentInstance.isOverWip(3, 2)).toBeTrue();
    expect(fixture.componentInstance.isOverWip(1, 2)).toBeFalse();
    expect(fixture.componentInstance.isOverWip(5, undefined)).toBeFalse();
  });

  it('should append the created task to the column on quick-add', () => {
    boardServiceSpy.getById.and.returnValue(of(boardResponse()));
    const fixture = createComponent();
    const column = fixture.componentInstance.board!.columns[0];
    taskServiceSpy.create.and.returnValue(of({
      id: 42,
      title: 'Nova tarefa',
      type: 'OTHER',
      priority: 'MEDIUM',
      position: 0
    } as any));

    fixture.componentInstance.startAddTask(column.id);
    fixture.componentInstance.newTaskTitle = 'Nova tarefa';
    fixture.componentInstance.submitAddTask(column);

    expect(column.tasks.length).toBe(1);
    expect(column.tasks[0].id).toBe(42);
    expect(column.taskCount).toBe(1);
    // O formulário de adição permanece aberto para cadastro rápido de várias tarefas em sequência.
    expect(fixture.componentInstance.addingToColumnId).toBe(column.id);
    expect(fixture.componentInstance.newTaskTitle).toBe('');
  });

  it('should block entering a column that reached its WIP limit', () => {
    boardServiceSpy.getById.and.returnValue(of(boardResponse()));
    const fixture = createComponent();
    const limited = fixture.componentInstance.board!.columns[1];
    limited.tasks.push({ id: 1 } as any, { id: 2 } as any);

    const predicate = fixture.componentInstance.canEnterColumn(limited);

    expect(predicate({} as any, { data: [] } as any)).toBeFalse();
    expect(predicate({} as any, { data: limited.tasks } as any)).toBeTrue();
  });

  it('should create a column and reload the board', () => {
    boardServiceSpy.getById.and.returnValue(of(boardResponse()));
    const fixture = createComponent();
    boardServiceSpy.createColumn.and.returnValue(of({} as any));

    fixture.componentInstance.startAddColumn();
    fixture.componentInstance.newColumnForm.name = 'Em revisão';
    fixture.componentInstance.submitAddColumn();

    expect(boardServiceSpy.createColumn).toHaveBeenCalledWith(1, jasmine.objectContaining({ name: 'Em revisão' }));
    expect(boardServiceSpy.getById).toHaveBeenCalledTimes(2);
    expect(fixture.componentInstance.isAddingColumn).toBeFalse();
  });

  it('should update a column and reload the board', () => {
    boardServiceSpy.getById.and.returnValue(of(boardResponse()));
    const fixture = createComponent();
    const column = fixture.componentInstance.board!.columns[0];
    boardServiceSpy.updateColumn.and.returnValue(of({} as any));

    fixture.componentInstance.startEditColumn(column);
    fixture.componentInstance.editColumnForm.name = 'Backlog renomeado';
    fixture.componentInstance.submitEditColumn(column);

    expect(boardServiceSpy.updateColumn).toHaveBeenCalledWith(column.id, jasmine.objectContaining({ name: 'Backlog renomeado' }));
    expect(fixture.componentInstance.editingColumnId).toBeNull();
  });

  it('should require a destination column before deleting a column with tasks', () => {
    boardServiceSpy.getById.and.returnValue(of(boardResponse()));
    const fixture = createComponent();
    const column = fixture.componentInstance.board!.columns[1];

    fixture.componentInstance.startDeleteColumn(column);
    fixture.componentInstance.confirmDeleteColumn(column);

    expect(boardServiceSpy.deleteColumn).not.toHaveBeenCalled();
  });

  it('should delete an empty column without asking for a destination', () => {
    boardServiceSpy.getById.and.returnValue(of(boardResponse()));
    const fixture = createComponent();
    const column = fixture.componentInstance.board!.columns[0];
    boardServiceSpy.deleteColumn.and.returnValue(of(undefined));

    fixture.componentInstance.startDeleteColumn(column);
    fixture.componentInstance.confirmDeleteColumn(column);

    expect(boardServiceSpy.deleteColumn).toHaveBeenCalledWith(column.id, undefined);
    expect(fixture.componentInstance.deletingColumnId).toBeNull();
  });

  it('should remove the task from the column when archived', () => {
    boardServiceSpy.getById.and.returnValue(of(boardResponse()));
    const fixture = createComponent();
    const column = fixture.componentInstance.board!.columns[0];
    const task = { id: 99, title: 'Tarefa X' } as any;
    column.tasks.push(task);
    column.taskCount = 1;
    taskServiceSpy.archive.and.returnValue(of(undefined));
    spyOn(window, 'confirm').and.returnValue(true);
    fixture.detectChanges();
    const trigger = fixture.nativeElement.querySelector('.task-menu-trigger') as HTMLButtonElement;
    const card = trigger.closest('.task-card')!;
    const pressed = jasmine.createSpy('card mousedown');
    card.addEventListener('mousedown', pressed);
    trigger.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }));
    expect(pressed).not.toHaveBeenCalled();
    const rect = card.getBoundingClientRect();
    card.dispatchEvent(new MouseEvent('mousedown', {
      bubbles: true, button: 0, buttons: 1, detail: 1, clientX: rect.left + 4, clientY: rect.top + 4
    }));
    document.dispatchEvent(new MouseEvent('mousemove', {
      bubbles: true, buttons: 1, clientX: rect.left + 24, clientY: rect.top + 4
    }));
    expect(document.querySelector('.cdk-drag-preview')).not.toBeNull();
    document.dispatchEvent(new MouseEvent('mouseup', { bubbles: true }));
    trigger.click();
    fixture.detectChanges();
    document.querySelector<HTMLButtonElement>('.archive-action')!.click();

    expect(taskServiceSpy.archive).toHaveBeenCalledWith(99);
    expect(column.tasks).not.toContain(task);
    expect(column.taskCount).toBe(0);
    expect(window.confirm).toHaveBeenCalled();
  });
});
