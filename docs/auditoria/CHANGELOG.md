# Histórico da auditoria devBoard

## 1.2.0 — 2026-11-05 (iniciada em 04/11)

- revalida a baseline `4035bd6`, preservando o relatório histórico de setembro;
- registra 24 achados com severidade, tipo de evidência, impacto, ação e critério de fechamento;
- executa os 177 testes backend em PostgreSQL 16 descartável e os 106 testes Angular;
- confirma ambos os builds e mede a cobertura Angular atual, sem reaproveitar o percentual backend antigo;
- reproduz mutações de tarefas arquivadas, dono omitido, rollback de invalidação/expiração e conclusão ausente ao excluir coluna;
- distingue os conflitos 409 atuais dos erros 500 relatados na rodada anterior;
- entrega relatório interativo autocontido, pauta selecionável, relatório técnico e snapshot JSON;
- verifica interações, persistência da pauta, temas e ausência de overflow em 320, 736 e 1024 px;
- não altera implementação funcional, migrations ou testes do produto.

## 1.1.1 — 2026-09-21

- torna o tema claro de alto contraste o padrão do HTML e do PDF;
- mantém o tema escuro disponível pelo botão **Tema**;
- melhora a legibilidade de cards, tabelas, indicadores e evidências impressas;
- adiciona um guia independente para o professor abrir e regenerar a auditoria.

## 1.1.0 — 2026-09-21

- incorpora as quatro etapas da atividade de Auditoria de Configuração de Software;
- responde aos 30 itens obrigatórios do checklist com evidências;
- formaliza a classificação Grave, Médio e Leve e propostas de solução;
- adiciona análise reproduzível de estrutura, nomenclatura, duplicação, Git e automação;
- reexecuta 121 testes de backend, 61 testes de frontend e os dois builds;
- atualiza as métricas de cobertura e produz uma versão PDF validada visualmente.

## 1.0.0 — 2026-09-18

- estabelece a linha de base técnica spec-driven;
- cataloga 37 achados de segurança, negócio, arquitetura, qualidade e implementação;
- compara a aplicação com nove especificações e 122 critérios de aceite;
- inclui atlas navegável do código, roadmap e roteiro para a apresentação.
