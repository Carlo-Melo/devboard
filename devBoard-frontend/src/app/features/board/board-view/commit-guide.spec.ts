import { BoardResponse } from '../../../core/models/board.models';
import { TaskSummaryResponse } from '../../../core/models/task.models';
import { commitGuide } from './commit-guide';

describe('commitGuide', () => {
  const board = { githubRepoOwner: 'equipe', githubRepoName: 'app', defaultBaseBranch: 'main' } as BoardResponse;
  const task = { id: 52, title: 'Correção $(exemplo)' } as TaskSummaryResponse;

  it('deriva a branch do ID e mantém o título fora do shell', () => {
    const result = commitGuide(board, task, 'command');
    expect(result.branch).toBe('feature/task-52-trabalho');
    expect(result.text).toContain('git commit -m "chore: registrar progresso #52"');
    expect(result.text).toContain('git push origin "HEAD:refs/heads/$branch"');
    expect(result.text).not.toContain(task.title);
  });

  it('bloqueia a branch base e valores inseguros sem recorrer a outra branch', () => {
    for (const branch of ['main', '-f', "fix/a'b", 'bad\nbranch', 'a/../b']) {
      expect(commitGuide(board, { ...task, branch }, 'command').text).toBeUndefined();
    }
    expect(commitGuide({ ...board, githubRepoName: undefined }, task, 'prompt').text).toBeUndefined();
  });
});
