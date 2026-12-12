-- O PostgreSQL cria índice para chave primária e UNIQUE, mas não para chave
-- estrangeira. Sem índice, toda busca pela coluna e toda checagem feita quando
-- a linha referenciada é apagada (ou tem o id alterado) precisa ler a tabela
-- inteira. Estas são as 7 chaves estrangeiras que ainda estavam sem índice.

-- Caso mais pesado: o job diário que apaga sessões encerradas remove em cascata
-- os refresh tokens, e cada token removido apaga em cascata o token que o
-- substituiu (replaced_by). Sem índice, são milhares de leituras completas da
-- tabela por lote. A coluna só é preenchida em tokens já usados, por isso o
-- índice é parcial.
CREATE INDEX idx_refresh_tokens_replaced_by ON refresh_tokens (replaced_by)
    WHERE replaced_by IS NOT NULL;

-- Ingressos de um item de pedido.
CREATE INDEX idx_tickets_order_item_id ON tickets (order_item_id);

-- A exportação de dados (LGPD) busca as transferências enviadas e recebidas
-- pelo usuário.
CREATE INDEX idx_ticket_transfers_from_user_id ON ticket_transfers (from_user_id);
CREATE INDEX idx_ticket_transfers_to_user_id ON ticket_transfers (to_user_id);

-- Colunas de auditoria administrativa: registram qual admin agiu. Só as de
-- suspensão e revisão ficam vazias na maior parte das linhas (índice parcial).
CREATE INDEX idx_payout_blocks_blocked_by ON payout_blocks (blocked_by);

CREATE INDEX idx_users_suspended_by ON users (suspended_by)
    WHERE suspended_by IS NOT NULL;

CREATE INDEX idx_payouts_reviewed_by ON payouts (reviewed_by)
    WHERE reviewed_by IS NOT NULL;
