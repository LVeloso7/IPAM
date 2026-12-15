-- Sinal de vida: atualizado a cada consulta. Coleta "em andamento" sem sinal
-- recente morreu com o processo (reinício, queda) e pode ser encerrada.
ALTER TABLE coleta_atividade ADD COLUMN ultimo_sinal TIMESTAMPTZ;
UPDATE coleta_atividade SET ultimo_sinal = COALESCE(concluida_em, iniciada_em);
ALTER TABLE coleta_atividade
    ALTER COLUMN ultimo_sinal SET DEFAULT now(),
    ALTER COLUMN ultimo_sinal SET NOT NULL;