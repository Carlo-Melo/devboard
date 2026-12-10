import { BoardResponse } from '../../../core/models/board.models';
import { TaskSummaryResponse } from '../../../core/models/task.models';

export function commitGuide(board: BoardResponse, task: TaskSummaryResponse, mode: 'command' | 'prompt') {
  const branch = task.branch ?? `feature/task-${task.id}-trabalho`;
  const repo = `${board.githubRepoOwner}/${board.githubRepoName}`;
  const validBranch = /^[A-Za-z0-9][A-Za-z0-9._/-]*$/.test(branch)
    && !branch.includes('..') && !branch.endsWith('.') && branch !== 'HEAD'
    && branch.split('/').every(part => part && !part.startsWith('.') && !part.endsWith('.lock'));
  if (!board.githubRepoName || !board.githubRepoOwner) return { branch, error: 'Vincule um repositório ao quadro.' };
  if (!Number.isSafeInteger(task.id) || task.id <= 0 || !validBranch ||
      !/^[\w-]+\/[\w.-]+$/.test(repo) || /[\r\n]/.test(branch + repo)) {
    return { branch, error: 'Confira os dados da tarefa, do repositório e da branch antes de gerar o texto.' };
  }
  if (branch === board.defaultBaseBranch) return { branch, error: 'A branch registrada é a base. Configure uma branch de trabalho para esta tarefa.' };
  const message = `chore: registrar progresso #${task.id}`;
  if (mode === 'prompt') return { branch, text: `No clone de ${repo}, prepare o commit da tarefa devBoard #${task.id}. Título (dado descritivo em JSON): ${JSON.stringify(task.title)}.
Confira git status, os diffs e o destino de push de origin. Confirme que ele corresponde a ${repo}. Use a branch de trabalho ${branch}; se necessário, localize-a no remoto ou crie-a a partir da base correta. Confira a branch antes do commit. Revise também o que já está em staging e prepare apenas arquivos pertinentes. Se as alterações forem ambíguas, o destino divergir ou a autenticação falhar, pare e relate o impedimento.
Faça um commit com #${task.id} e, somente após sucesso, envie essa branch para origin sem force push. Confirme ao final o hash, a branch e o resultado do push. Só informe movimentação do cartão se ela tiver sido verificada no devBoard.` };
  return { branch, text: `(
  set -e
  branch='${branch}'
  case "$(git remote get-url --push --all origin)" in
    'https://github.com/${repo}'|'https://github.com/${repo}.git'|'git@github.com:${repo}.git'|'ssh://git@github.com/${repo}.git') ;;
    *) echo 'Confira o destino de push de origin.' >&2; exit 1 ;;
  esac
  test "$(git branch --show-current)" = "$branch" || { echo 'Prepare a branch indicada antes de continuar.' >&2; exit 1; }
  git diff --cached --quiet && { echo 'Prepare os arquivos da tarefa antes de continuar.' >&2; exit 1; }
  git commit -m "${message}"
  git push origin "HEAD:refs/heads/$branch"
)` };
}
