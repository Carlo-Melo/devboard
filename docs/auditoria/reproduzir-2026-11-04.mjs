// Execute somente contra a instância descartável da auditoria.
import { createHash } from 'node:crypto';
import { execFileSync } from 'node:child_process';
import { writeFileSync } from 'node:fs';
const base = 'http://127.0.0.1:18084';
const pg = 'C:/Program Files/PostgreSQL/16/bin/psql.exe';
const sql = text => execFileSync(pg, ['-h','127.0.0.1','-p','55434','-U','audit','-d','devboard_audit','-At','-c',text], {encoding:'utf8'}).trim();
const results = [];
async function req(method, path, data, token) {
  const r = await fetch(base + path, { method, headers: {'Content-Type':'application/json', ...(token ? {Authorization:`Bearer ${token}`} : {})}, ...(data ? {body:JSON.stringify(data)} : {}) });
  const text = await r.text(); let body; try {body=JSON.parse(text);} catch {body=text;}
  return {status:r.status,body};
}
const tag = Date.now();
const reg = await req('POST','/api/auth/register',{username:`audit-${tag}`,email:`audit-${tag}@example.invalid`,password:'AuditOnly123',confirmPassword:'AuditOnly123'});
if(reg.status!==201) throw Error('Instância isolada indisponível: '+reg.status);
const token=reg.body.token;
const project=await req('POST','/api/projects',{name:`Auditoria ${tag}`},token);
if(project.status!==201) throw Error('Projeto: '+JSON.stringify(project));
const projectId=project.body.id, boardId=project.body.boards[0].id;
const board=await req('GET',`/api/boards/${boardId}`,null,token);
const cols=board.body.columns;
const create=async col => {
 const r=await req('POST','/api/tasks',{columnId:col,title:'Tarefa de auditoria'},token);
 if(r.status!==201) throw Error('Tarefa: '+JSON.stringify(r)); return r.body;
};
const archived=await create(cols[0].id);
await req('DELETE',`/api/tasks/${archived.id}`,null,token);
results.push({case:'Editar tarefa arquivada',expected:'404 ou 409',actual:(await req('PUT',`/api/tasks/${archived.id}`,{title:'Editada após arquivar'},token)).status});
results.push({case:'Mover tarefa arquivada',expected:'404 ou 409',actual:(await req('PUT',`/api/tasks/${archived.id}/move`,{columnId:cols[1].id,position:0},token)).status});
results.push({case:'Comentar tarefa arquivada',expected:'404 ou 409',actual:(await req('POST',`/api/tasks/${archived.id}/comments`,{content:'Comentário após arquivar'},token)).status});
const active=await create(cols[2].id);
results.push({case:'Excluir coluna com destino igual à origem',expected:'400 ou 409',actual:(await req('DELETE',`/api/columns/${cols[2].id}?moveTasksTo=${cols[2].id}`,null,token)).status});
results.push({case:'Excluir coluna contendo apenas tarefa arquivada',expected:'409 ou migração explícita',actual:(await req('DELETE',`/api/columns/${cols[1].id}`,null,token)).status});
const deleted=await req('DELETE',`/api/columns/${cols[2].id}?moveTasksTo=${cols.find(c=>c.role==='DONE').id}`,null,token);
const movedByDelete=await req('GET',`/api/tasks/${active.id}`,null,token);
results.push({case:'Excluir coluna movendo tarefa para DONE',expected:'204 e completedAt preenchido',actual:`${deleted.status} e completedAt=${movedByDelete.body.completedAt}`});
const members=await req('GET',`/api/projects/${projectId}/members`,null,token);
results.push({case:'Dono na lista de membros',expected:'1 participante (dono)',actual:Array.isArray(members.body)?`${members.body.length} participantes`:members.status});
const pendingRaw=`audit-pending-${tag}`, pendingHash=createHash('sha256').update(pendingRaw).digest('hex');
for(let i=0;i<5;i++) await req('POST','/api/auth/reset-password',{token:pendingRaw,newPassword:'AuditOther123',confirmPassword:'AuditOther123'});
const userId=sql(`SELECT id FROM users WHERE username='audit-${tag}'`);
sql(`INSERT INTO password_reset_tokens(user_id,token_hash,expires_at) VALUES (${Number(userId)},'${pendingHash}',NOW()+INTERVAL '1 day')`);
const limited=await req('POST','/api/auth/reset-password',{token:pendingRaw,newPassword:'AuditOther123',confirmPassword:'AuditOther123'});
results.push({case:'Persistir invalidação após excesso de tentativas',expected:'429 e EXPIRED',actual:`${limited.status} e ${sql(`SELECT status FROM password_reset_tokens WHERE token_hash='${pendingHash}'`)}`});
const expiredRaw=`audit-expired-${tag}`, expiredHash=createHash('sha256').update(expiredRaw).digest('hex');
sql(`INSERT INTO password_reset_tokens(user_id,token_hash,expires_at) VALUES (${Number(userId)},'${expiredHash}',NOW()-INTERVAL '1 day')`);
const expiredResult=await req('GET',`/api/auth/reset-password/validate-token?token=${expiredRaw}`);
results.push({case:'Persistir expiração de token vencido',expected:'400 e EXPIRED',actual:`${expiredResult.status} e ${sql(`SELECT status FROM password_reset_tokens WHERE token_hash='${expiredHash}'`)}`});
writeFileSync(new URL('./evidencias/2026-11-04/reproducoes.json',import.meta.url),JSON.stringify({environment:'PostgreSQL descartável 127.0.0.1:55434; API 18084',results},null,2));
console.log(JSON.stringify(results,null,2));
