-- No máximo uma coleta sob demanda em andamento no IPAM todo: cliques de
-- várias pessoas nunca viram uma rajada de consultas no FortiAnalyzer.
CREATE UNIQUE INDEX uq_coleta_sob_demanda_em_andamento
    ON coleta_atividade (origem)
    WHERE origem = 'SOB_DEMANDA' AND situacao = 'EM_ANDAMENTO';

-- Último pedido de cada faixa (intervalo mínimo entre atualizações).
CREATE INDEX ix_coleta_faixa_iniciada
    ON coleta_atividade (faixa, iniciada_em DESC)
    WHERE faixa IS NOT NULL;