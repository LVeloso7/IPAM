-- Nova origem de coleta: RETROATIVA (busca dias passados, uma janela por dia).
-- O CHECK original foi criado sem nome na V12; o PostgreSQL o chamou de coleta_atividade_origem_check.
ALTER TABLE coleta_atividade DROP CONSTRAINT coleta_atividade_origem_check;
ALTER TABLE coleta_atividade
    ADD CONSTRAINT ck_coleta_origem CHECK (origem IN ('AGENDADA', 'SOB_DEMANDA', 'RETROATIVA'));

-- No máximo uma janela retroativa em andamento por vez.
CREATE UNIQUE INDEX uq_coleta_retroativa_em_andamento
    ON coleta_atividade (origem)
    WHERE origem = 'RETROATIVA' AND situacao = 'EM_ANDAMENTO';