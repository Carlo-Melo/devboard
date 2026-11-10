import fs from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {metadata,validation,findings,modules,progress,plans} from './dados-2026-11-04.mjs';
const here=path.dirname(fileURLToPath(import.meta.url));
const root=path.resolve(here,'../..');
const source=p=>fs.readFileSync(path.join(root,p),'utf8');
const walk=dir=>fs.readdirSync(path.join(root,dir),{withFileTypes:true}).flatMap(e=>e.isDirectory()?walk(`${dir}/${e.name}`):[`${dir}/${e.name}`]);
const files=[...walk('devBoard-backend/src'),...walk('devBoard-frontend/src')];
const enriched=findings.map(f=>({...f,evidence:f.evidence.map(([p,needle,reason])=>{
 const lines=source(p).split(/\r?\n/);const index=lines.findIndex(l=>l.includes(needle));
 if(index<0)throw Error(`Evidência não encontrada ${f.id}: ${p} / ${needle}`);
 return {path:p,line:index+1,reason,excerpt:lines.slice(index,Math.min(index+3,lines.length)).join('\n')};
})}));
const reproPath=path.join(here,'evidencias/2026-11-04/reproducoes.json');
const previousPath=path.join(here,'resultados-2026-11-04.json');
const previous=fs.existsSync(previousPath)?JSON.parse(fs.readFileSync(previousPath,'utf8')):null;
if(!fs.existsSync(reproPath)&&!previous)throw Error('Faltam as reproduções locais e o snapshot consolidado. Execute reproduzir-2026-11-04.mjs na instância isolada.');
const reproductions=fs.existsSync(reproPath)?JSON.parse(fs.readFileSync(reproPath,'utf8')):previous.reproductions;
const production=files.filter(p=>(p.includes('/src/main/java/')&&p.endsWith('.java'))||(p.includes('devBoard-frontend/src/')&&/\.(ts|html|scss)$/.test(p)&&!p.endsWith('.spec.ts')));
const inventory={
 'Baseline auditada':metadata.baseCommit,
 'Arquivos Java de produção':files.filter(p=>p.includes('/src/main/java/')&&p.endsWith('.java')).length,
 'Classes Java de teste':files.filter(p=>p.includes('/src/test/')&&p.endsWith('.java')).length,
 'Arquivos Angular de teste':files.filter(p=>p.endsWith('.spec.ts')).length,
 'Migrations SQL':files.filter(p=>p.includes('/db/changelog/')&&p.endsWith('.sql')).length,
 'Linhas de produção (Java, TS, HTML e SCSS)':production.reduce((n,p)=>n+source(p).split(/\r?\n/).length,0),
 'Critérios funcionais de aceite (8 specs)':modules.slice(0,8).reduce((n,m)=>n+(source('docs/'+m[3]).match(/^- \[[ x]\]/gm)||[]).length,0),
 'Estado da árvore antes da auditoria':'Limpo; alterações desta rodada limitadas à documentação e aos geradores de auditoria.'
};
const result={metadata,validation,findings:enriched,modules,progress,plans,inventory,reproductions};
fs.writeFileSync(previousPath,JSON.stringify(result,null,2)+'\n');
const fragment=fs.readFileSync(path.join(here,'modelo-2026-11-04.html'),'utf8').replace('__AUDIT_DATA__',JSON.stringify(result).replace(/</g,'\\u003c'));
fs.writeFileSync(path.join(here,'relatorio-2026-11-04.html'),fs.readFileSync(path.join(here,'pagina-2026-11-04.html'),'utf8').replace('__AUDIT_FRAGMENT__',fragment));
const visualDir=process.argv[2];
if(visualDir){fs.mkdirSync(visualDir,{recursive:true});fs.writeFileSync(path.join(visualDir,'auditoria-devboard.html'),fragment);}
const counts=['Crítica','Alta','Média','Baixa'].map(s=>`${enriched.filter(f=>f.severity===s).length} ${s.toLowerCase()}`).join(' · ');
const md=[`# Auditoria devBoard — 04–05/11/2026 (1.2.0)`, '',metadata.verdict,'',`Baseline: \`${metadata.baseCommit}\`. Início: 04/11; conclusão: 05/11/2026. ${metadata.scope}`,'',`**${enriched.length} achados:** ${counts}. Severidade é julgamento técnico; não é CVSS nem probabilidade medida.`,'',
 '## Validação executada','',
 '- Backend: **177 testes passaram**, sem falhas/erros; Maven verify e empacotamento concluídos contra PostgreSQL 16 descartável (porta 55434). Clientes externos mockados.',
 '- Frontend: **106 testes passaram**; linhas **69,17%**, statements 62,21%, branches 48,43%, funções 45,59%. Cobertura do código instrumentado, não certificação do repositório inteiro.',
 '- Angular production: build passou, bundle inicial 328,50 kB; chunk contém `http://localhost:8080/api`.',
 '- Cobertura backend: não medida nesta rodada. Não reutilizar os percentuais da auditoria de setembro.',
 '- Logs atuais: `evidencias/2026-11-04/`. Essa pasta é local e ignorada pelo Git; os resultados resumidos estão versionados em `resultados-2026-11-04.json`.',
 `- ${validation.initialAttempt}`,`- ${validation.console}`,'',
 '## Ordem de decisão','',...Object.entries(plans).flatMap(([phase,p])=>[`### ${p.title}`,'',`**${p.decision}.** ${p.reason}`,'',`Pauta: ${p.ids.join(', ')}.`,'']),
 'Esforços P/M/G são relativos: localizado / vários componentes e contratos / módulo transversal. Não são estimativas de horas. Resolver os bloqueadores não declara o projeto pronto: é necessário reexecutar os critérios de aceite.','',
 '## Resultados das reproduções','', '| Caso | Esperado | Obtido |','|---|---|---|',...reproductions.results.map(r=>`| ${r.case} | ${r.expected} | ${r.actual} |`),'',
 'Os 409 de exclusão de coluna são controles observados, não falhas 500 atuais. A perda de completedAt ao transferir para DONE é o defeito reproduzido no lote. A exigência de bloquear mutações de tarefa arquivada é uma política operacional recomendada; a spec não detalha todos esses retornos e deve ser explicitada.','',
 '## Módulos','', '| Módulo | Avaliação | Evidência e pendência |','|---|---|---|',...modules.map(m=>`| ${m[0]} | ${m[1]} | ${m[2]} |`),'',
 '## Achados e critérios para fechar','',...enriched.flatMap(f=>[`### ${f.id} — ${f.title}`,'',`**${f.severity} · ${f.kind} · ${f.proof} · ${f.area} · Esforço ${f.effort}**`,'',f.problem,'',`**Impacto:** ${f.impact}`,'',`**Cenário:** ${f.scenario}`,'',`**Ação:** ${f.fix}`,'',`**Aceite da correção:** ${f.accept}`,'',...f.evidence.map(e=>`- [${e.path}:${e.line}](../../${e.path}) — ${e.reason}`),'']),
 '## Evolução desde a auditoria anterior','',...progress.map(p=>`- **${p[0]} — ${p[1]}:** ${p[2]}`),'',
 '## Método e limites','',...metadata.limits.map(l=>`- ${l}`),'',
 'Revisão estática dirigida pelos riscos e critérios das specs, builds, suíte atual e reproduções locais selecionadas. As evidências indicam arquivos e linhas da baseline. Não foi atribuído percentual artificial de conclusão. Os itens de presença/ausência foram verificados por inventário; isso não substitui testes de aceite.','',
 'Referências primárias: o [Spring documenta o rollback por exceções runtime](https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/rolling-back.html); o [Angular documenta a seleção de ambientes por configuração](https://angular.dev/tools/cli/environments); a [RFC 9700 descreve a proteção CSRF no OAuth](https://www.rfc-editor.org/rfc/rfc9700.html#section-4.7). A aplicação dessas regras aos fluxos locais é uma análise desta auditoria.','',
 '## Manutenção desta rodada','',
 '- Abrir `relatorio-2026-11-04.html`: relatório interativo autocontido; as escolhas da pauta ficam apenas no navegador.',
 '- `node docs/auditoria/gerar-2026-11-04.mjs` recompõe HTML/Markdown/JSON usando a fotografia. **Não executa testes nem cria uma auditoria nova.** Os dados precisam ser revalidados antes de mudar data/versão.',
 '- `reproduzir-2026-11-04.mjs` usa exclusivamente API 127.0.0.1:18084 e PostgreSQL descartável 127.0.0.1:55434, banco devboard_audit. Não deve apontar para ambiente real.',
 '- Nenhuma credencial real foi lida ou publicada; as instâncias isoladas usaram chaves exclusivamente de teste. Não foram aplicadas correções de produto.',''];
fs.writeFileSync(path.join(here,'auditoria-2026-11-04.md'),md.join('\n'));
console.log(JSON.stringify({findings:enriched.length,counts,inventory,html:'docs/auditoria/relatorio-2026-11-04.html'},null,2));
