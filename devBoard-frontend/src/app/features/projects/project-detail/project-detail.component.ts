import { Component, DestroyRef, ElementRef, OnInit, ViewChild, inject } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { BoardResponse } from '../../../core/models/board.models';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { BoardService } from '../../../core/services/board.service';
import { CommonModule } from '@angular/common';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { ProjectService } from '../../../core/services/project.service';
import { BoardSummaryResponse, ProjectResponse } from '../../../core/models/project.models';
import { ApiError } from '../../../core/models/api-error.model';
import { GithubRepoResponse } from '../../../core/models/github.models';
import { GithubService } from '../../../core/services/github.service';
import { EMPTY, Subject, catchError, map, of, switchMap, timer } from 'rxjs';
import { A11yModule } from '@angular/cdk/a11y';

@Component({
  selector: 'app-project-detail',
  standalone: true,
  imports: [CommonModule, RouterLink, ReactiveFormsModule, A11yModule],
  templateUrl: './project-detail.component.html',
  styleUrl: './project-detail.component.scss'
})
export class ProjectDetailComponent implements OnInit {
  private readonly destroyRef = inject(DestroyRef);
  private readonly repositoryRequests = new Subject<{ search: string; page: number; delay: number } | null>();
  @ViewChild('repositorySearchInput') set searchInput(input: ElementRef<HTMLInputElement> | undefined) {
    input?.nativeElement.focus();
  }
  showArchivedBoards = false;
  archivedBoards: BoardResponse[] = [];
  archivedPage = 0;
  archivedPages = 0;
  archivedLoading = false;
  boardBusyId: number | null = null;
  boardError: string | null = null;
  boardMessage: string | null = null;
  linkBoardId: number | null = null;
  repositories: GithubRepoResponse[] = [];
  repositoryPage = 0;
  repositoryPages = 0;
  repositoryLoading = false;
  repositoryLinking = false;
  repositoryError: string | null = null;
  repositoryConnectionHelp = false;
  repositorySelectorOpen = false;
  selectedRepository: GithubRepoResponse | null = null;
  readonly repositorySearch = this.fb.nonNullable.group({ search: [''] });
  readonly repositoryForm = this.fb.group({ repositoryId: [null as number | null, Validators.required] });

  readonly boardForm = this.fb.nonNullable.group({ name: ['', [Validators.required, Validators.minLength(3), Validators.maxLength(100)]], description: [''] });
  creatingBoard = false;
  showCreateBoardDialog = false;
  createBoardError: string | null = null;
  editingBoard: BoardResponse | null = null;
  loadingEditBoardId: number | null = null;
  project: ProjectResponse | null = null;
  isLoading = true;
  errorMessage: string | null = null;
  isArchiving = false;

  constructor(
    private projectService: ProjectService,
    private boards: BoardService,
    private github: GithubService,
    private fb: FormBuilder,
    private route: ActivatedRoute,
    private router: Router
  ) {}

  get canEdit(): boolean {
    return !!this.project?.currentUserOwner || this.project?.currentUserRole === 'ADMIN';
  }

  get isOwner(): boolean {
    return !!this.project?.currentUserOwner;
  }

  ngOnInit(): void {
    this.repositoryRequests.pipe(
      switchMap(request => request === null ? EMPTY : (request.delay ? timer(request.delay) : of(0)).pipe(
        switchMap(() => this.github.availableRepositories(request.search, request.page, 20)),
        map(result => ({ result, error: null as ApiError | null })),
        catchError((error: ApiError) => of({ result: null, error }))
      )),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(({ result, error }) => {
      this.repositoryLoading = false;
      if (result) {
        this.repositories = result.content;
        this.repositoryPage = result.page;
        this.repositoryPages = result.totalPages;
      } else if (error) {
        this.repositories = [];
        this.repositoryError = error.message;
        this.repositoryConnectionHelp = error.status === 403;
      }
    });
    this.repositorySearch.controls.search.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => {
      if (this.linkBoardId === null) return;
      this.selectedRepository = null;
      this.repositoryForm.reset();
      this.loadRepositories(0, 300);
    });
    const id = Number(this.route.snapshot.paramMap.get('id'));
    this.load(id);
  }

  private load(id: number): void {
    this.isLoading = true;
    this.projectService.getById(id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (project) => {
        this.project = project;
        this.isLoading = false;
      },
      error: (err: ApiError) => {
        this.errorMessage = err.status === 404
          ? 'Projeto não encontrado.'
          : 'Não foi possível carregar o projeto.';
        this.isLoading = false;
      }
    });
  }

  openCreateBoardDialog(): void {
    if (!this.canEdit || this.creatingBoard) return;
    this.editingBoard = null;
    this.boardForm.reset();
    this.createBoardError = null;
    this.showCreateBoardDialog = true;
  }

  openEditBoardDialog(board: BoardSummaryResponse): void {
    if (!this.canEdit || this.loadingEditBoardId !== null || this.creatingBoard) return;
    this.loadingEditBoardId = board.id;
    this.boardError = null;
    this.boards.getById(board.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: details => {
        this.loadingEditBoardId = null;
        this.editingBoard = details;
        this.boardForm.reset({ name: details.name, description: details.description ?? '' });
        this.createBoardError = null;
        this.showCreateBoardDialog = true;
      },
      error: (error: ApiError) => { this.loadingEditBoardId = null; this.boardError = error.message; }
    });
  }

  closeCreateBoardDialog(): void {
    if (this.creatingBoard) return;
    this.showCreateBoardDialog = false;
  }

  createBoard(): void {
    if (!this.project || !this.canEdit || this.boardForm.invalid || this.creatingBoard) { this.boardForm.markAllAsTouched(); return; }
    this.creatingBoard = true;
    this.createBoardError = null;
    if (this.editingBoard) {
      const boardId = this.editingBoard.id;
      this.boards.update(boardId, this.boardForm.getRawValue()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: board => {
          this.creatingBoard = false;
          const summary = this.project?.boards.find(item => item.id === boardId);
          if (summary) summary.name = board.name;
          this.showCreateBoardDialog = false;
          this.editingBoard = null;
          this.boardMessage = 'Board atualizado.';
        },
        error: (error: ApiError) => { this.creatingBoard = false; this.createBoardError = error.message; }
      });
      return;
    }
    this.boards.create(this.project.id, this.boardForm.getRawValue()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: board => { this.creatingBoard = false; this.router.navigate(['/boards', board.id]); },
      error: (error: ApiError) => { this.creatingBoard = false; this.createBoardError = error.message; }
    });
  }

  archive(): void {
    if (!this.project) {
      return;
    }
    if (!confirm(`Arquivar o projeto "${this.project.name}"? Ele deixará de aparecer na listagem.`)) {
      return;
    }

    this.isArchiving = true;
    this.projectService.archive(this.project.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => this.router.navigateByUrl('/projects/list'),
      error: (err: ApiError) => {
        this.isArchiving = false;
        this.errorMessage = err.message;
      }
    });
  }

  initials(name: string): string {
    return name.slice(0, 2).toUpperCase();
  }

  openRepositoryLink(board: BoardSummaryResponse): void {
    if (!this.canEdit || board.githubLinked || this.repositoryLoading || this.repositoryLinking) return;
    this.linkBoardId = board.id;
    this.boardMessage = null;
    this.repositories = [];
    this.repositorySelectorOpen = false;
    this.selectedRepository = null;
    this.repositorySearch.reset({ search: '' }, { emitEvent: false });
    this.repositoryForm.reset();
    this.loadRepositories(0);
  }

  closeRepositoryLink(): void {
    if (this.repositoryLinking) return;
    this.repositoryRequests.next(null);
    this.repositoryLoading = false;
    this.repositorySelectorOpen = false;
    this.linkBoardId = null;
    this.repositoryError = null;
  }

  loadRepositories(page: number, delay = 0): void {
    if (this.linkBoardId === null || this.repositoryLinking || page < 0) return;
    this.repositoryLoading = true;
    this.repositoryError = null;
    this.repositoryConnectionHelp = false;
    this.repositories = [];
    this.repositoryRequests.next({ search: this.repositorySearch.getRawValue().search.trim(), page, delay });
  }

  selectRepository(repository: GithubRepoResponse, trigger: HTMLButtonElement): void {
    if (repository.linked || this.repositoryLinking) return;
    this.selectedRepository = repository;
    this.repositoryForm.controls.repositoryId.setValue(repository.id);
    this.closeRepositorySelector(trigger);
  }

  closeRepositorySelector(trigger: HTMLButtonElement): void {
    this.repositorySelectorOpen = false;
    trigger.focus();
  }

  linkRepository(board: BoardSummaryResponse): void {
    if (!this.canEdit || board.githubLinked || this.linkBoardId !== board.id || this.repositoryForm.invalid || this.repositoryLoading || this.repositoryLinking) return;
    const repository = this.selectedRepository;
    if (repository?.id !== this.repositoryForm.value.repositoryId || repository?.linked) return;
    if (!repository) return;
    this.repositoryLinking = true;
    this.repositoryError = null;
    this.repositoryConnectionHelp = false;
    this.github.link(board.id, repository.id, repository.defaultBranch || 'main', [])
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: () => {
          board.githubLinked = true;
          this.repositoryLinking = false;
          this.linkBoardId = null;
          this.boardMessage = `Repositório ${repository.fullName} vinculado ao quadro "${board.name}". A sincronização inicial foi agendada.`;
        },
        error: (error: ApiError) => { this.repositoryLinking = false; this.repositoryError = error.message; }
      });
  }

  canArchiveBoard(board: { name: string; defaultBoard: boolean }): boolean {
    return this.canEdit && !board.defaultBoard && board.name.trim().toLowerCase() !== 'main board';
  }

  archiveBoard(board: { id: number; name: string; defaultBoard: boolean }): void {
    if (!this.project || !this.canArchiveBoard(board) || this.boardBusyId !== null) return;
    if (!confirm(`Arquivar o board "${board.name}"? As tarefas e atividades serão preservadas. O repositório ficará disponível para outro board ativo.`)) return;
    this.boardBusyId = board.id; this.boardError = null; this.boardMessage = null;
    this.boards.archive(board.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.project!.boards = this.project!.boards.filter(item => item.id !== board.id);
        this.boardBusyId = null; this.boardMessage = `Board "${board.name}" arquivado. Suas tarefas e atividades foram preservadas.`;
        if (this.showArchivedBoards) this.loadArchivedBoards(0);
      },
      error: (error: ApiError) => { this.boardBusyId = null; this.boardError = error.message; }
    });
  }

  toggleArchivedBoards(): void {
    if (!this.canEdit) return;
    this.showArchivedBoards = !this.showArchivedBoards;
    if (this.showArchivedBoards) this.loadArchivedBoards(0);
  }

  loadArchivedBoards(page: number): void {
    if (!this.project || !this.canEdit || this.archivedLoading || page < 0) return;
    this.archivedLoading = true; this.boardError = null;
    this.boards.listArchived(this.project.id, page).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: result => { this.archivedBoards = result.content; this.archivedPage = result.page; this.archivedPages = result.totalPages; this.archivedLoading = false; },
      error: (error: ApiError) => { this.archivedLoading = false; this.boardError = error.message; }
    });
  }

  restoreBoard(board: BoardResponse): void {
    if (!this.project || !this.canEdit || this.boardBusyId !== null) return;
    this.boardBusyId = board.id; this.boardError = null; this.boardMessage = null;
    this.boards.restore(board.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: restored => {
        this.project!.boards.push({ id: restored.id, name: restored.name, defaultBoard: restored.defaultBoard, githubLinked: !!restored.githubRepoId });
        this.boardBusyId = null; this.boardMessage = `Board "${board.name}" restaurado.`;
        this.loadArchivedBoards(0);
      },
      error: (error: ApiError) => { this.boardBusyId = null; this.boardError = error.message; }
    });
  }
}
