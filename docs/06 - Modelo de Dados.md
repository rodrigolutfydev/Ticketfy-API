# Ticketfy 06 - Modelo de Dados

Dec 11, 2026

## Fonte

Este documento descreve o banco como ele fica depois das migrations V1 a V29 (não existe V7). O diagrama da seção 2 foi gerado a partir do catálogo de um PostgreSQL 16 com todas as migrations aplicadas, então as colunas, chaves e relacionamentos são os do banco real, não um modelo planejado. Quando uma migration nova mudar o esquema, o diagrama e as tabelas abaixo precisam ser atualizados no mesmo PR.

O modelo orientado a objetos (entidades JPA, enums e métodos) está no [04 - Diagrama de Classes de Domínio](04%20-%20Diagrama%20de%20Classes%20de%20Dom%C3%ADnio.md). Aqui o foco é o banco: tabelas, chaves, restrições, índices e travas.

## 1. Tabelas por domínio

São 19 tabelas, sem contar a `flyway_schema_history`, que o Flyway usa para registrar as migrations aplicadas.

| Domínio | Tabela | O que guarda |
| --- | --- | --- |
| Contas e acesso | `users` | Contas de comprador, organizador e admin. Login por senha ou Google. A exclusão anonimiza a conta (`deleted_at`) e a suspensão registra qual admin suspendeu (`suspended_by`). |
| Contas e acesso | `auth_sessions` | Sessões de login, que expiram ou são revogadas com um motivo. |
| Contas e acesso | `refresh_tokens` | Tokens de renovação da sessão, guardados só como hash SHA-256. Cada token usado aponta para o que o substituiu (`replaced_by`). |
| Contas e acesso | `password_reset_tokens` | Pedidos de recuperação de senha, também guardados só como hash. |
| Eventos e venda | `events` | Eventos do organizador, com categoria, destaque e cancelamento. |
| Eventos e venda | `ticket_types` | Lotes de ingresso: preço, estoque (`quantity_total` e `quantity_sold`) e limites por pedido e por comprador. |
| Eventos e venda | `coupons` | Cupons de desconto de um evento, com limite de usos total e por comprador. |
| Eventos e venda | `ticket_type_buyer_counts` | Quantos ingressos de cada lote cada comprador já levou, para aplicar o limite por comprador. |
| Eventos e venda | `coupon_buyer_uses` | Quantas vezes cada comprador usou cada cupom. |
| Pedidos e pagamento | `orders` | Pedido com status, prazo da reserva (`expires_at`), valores (subtotal, desconto, taxa da plataforma e líquido) e chave de idempotência. |
| Pedidos e pagamento | `order_items` | Itens do pedido: lote, preço unitário e quantidade. |
| Pedidos e pagamento | `payments` | Tentativas de pagamento de um pedido. Pode haver várias, mas só uma aprovada. |
| Ingressos | `tickets` | Um registro por ingresso emitido, com código único, dono atual, status e horário de uso no check-in. |
| Ingressos | `ticket_transfers` | Histórico de transferências de ingresso entre usuários. Só aceita inserção. |
| Financeiro do organizador | `organizer_ledger_entries` | Extrato do organizador: crédito de venda (`SALE_CREDIT`), débito de reembolso (`REFUND_DEBIT`), débito de saque (`PAYOUT_DEBIT`) e estorno de saque (`PAYOUT_REVERSAL`). Só aceita inserção. |
| Financeiro do organizador | `payout_accounts` | Conta Pix de recebimento do organizador, uma por organizador. Documento e chave Pix ficam cifrados. |
| Financeiro do organizador | `payouts` | Saques solicitados, com cópia do destino, status e, quando o saque passa por análise, o admin que revisou. |
| Financeiro do organizador | `payout_blocks` | Bloqueio de saque aplicado por um admin, no máximo um por organizador. |
| Auditoria | `audit_log` | Registro de ações feitas por usuários ou pelo sistema: quem fez, o que fez e sobre qual alvo. Só aceita inserção. |

## 2. Diagrama entidade-relacionamento

O GitHub desenha o diagrama abaixo direto do código Mermaid. Como ler as pontas das linhas: `||` é exatamente um, `|o` é zero ou um, `o{` é zero ou muitos e `o|` é zero ou um (aparece nas relações um para um, como entre `users` e `payout_accounts`). O texto em cada linha é a coluna da chave estrangeira. `PK` marca chave primária, `FK` chave estrangeira e `UK` valor único.

```mermaid
erDiagram
    users |o--o{ audit_log : "actor_id"
    users ||--o{ auth_sessions : "user_id"
    coupons ||--o{ coupon_buyer_uses : "coupon_id"
    users ||--o{ coupon_buyer_uses : "user_id"
    events ||--o{ coupons : "event_id"
    users ||--o{ events : "organizer_id"
    orders ||--o{ order_items : "order_id"
    ticket_types ||--o{ order_items : "ticket_type_id"
    coupons |o--o{ orders : "coupon_id"
    users ||--o{ orders : "user_id"
    events |o--o{ organizer_ledger_entries : "event_id"
    orders |o--o{ organizer_ledger_entries : "order_id"
    users ||--o{ organizer_ledger_entries : "organizer_id"
    payouts |o--o{ organizer_ledger_entries : "payout_id"
    users ||--o{ password_reset_tokens : "user_id"
    orders ||--o{ payments : "order_id"
    users ||--o| payout_accounts : "organizer_id"
    users ||--o{ payout_blocks : "blocked_by"
    users ||--o| payout_blocks : "organizer_id"
    users ||--o{ payouts : "organizer_id"
    users |o--o{ payouts : "reviewed_by"
    refresh_tokens |o--o{ refresh_tokens : "replaced_by"
    auth_sessions ||--o{ refresh_tokens : "session_id"
    users ||--o{ ticket_transfers : "from_user_id"
    tickets ||--o{ ticket_transfers : "ticket_id"
    users ||--o{ ticket_transfers : "to_user_id"
    ticket_types ||--o{ ticket_type_buyer_counts : "ticket_type_id"
    users ||--o{ ticket_type_buyer_counts : "user_id"
    events ||--o{ ticket_types : "event_id"
    orders ||--o{ tickets : "order_id"
    order_items ||--o{ tickets : "order_item_id"
    users ||--o{ tickets : "owner_id"
    ticket_types ||--o{ tickets : "ticket_type_id"
    users |o--o{ users : "suspended_by"
    audit_log {
        uuid id PK
        varchar actor_type
        uuid actor_id FK
        varchar action
        varchar target_type
        uuid target_id
        jsonb details
        varchar correlation_id
        timestamptz created_at
    }
    auth_sessions {
        uuid id PK
        uuid user_id FK
        timestamptz created_at
        timestamptz last_used_at
        timestamptz expires_at
        timestamptz revoked_at
        varchar revoked_reason
    }
    coupon_buyer_uses {
        uuid coupon_id PK, FK
        uuid user_id PK, FK
        int uses
    }
    coupons {
        uuid id PK
        uuid event_id FK
        varchar code
        varchar discount_type
        numeric discount_value
        int max_uses
        int uses_count
        timestamptz starts_at
        timestamptz ends_at
        boolean active
        timestamptz first_used_at
        timestamptz created_at
        timestamptz updated_at
        int max_uses_per_buyer
    }
    events {
        uuid id PK
        varchar name
        text description
        varchar venue_name
        varchar address
        varchar city
        char state
        timestamptz starts_at
        timestamptz ends_at
        uuid organizer_id FK
        boolean active
        timestamptz created_at
        timestamptz updated_at
        varchar image_url
        boolean featured
        timestamptz cancelled_at
        varchar cancellation_reason
        varchar category
    }
    order_items {
        uuid id PK
        uuid order_id FK
        uuid ticket_type_id FK
        numeric unit_price
        int quantity
        timestamptz created_at
    }
    orders {
        uuid id PK
        uuid user_id FK
        varchar status
        numeric total_amount
        timestamptz expires_at
        varchar idempotency_key UK
        timestamptz created_at
        timestamptz updated_at
        bigint version
        numeric platform_fee_percent
        numeric platform_fee
        numeric net_amount
        numeric subtotal_amount
        numeric discount_amount
        uuid coupon_id FK
        varchar coupon_code
    }
    organizer_ledger_entries {
        uuid id PK
        uuid organizer_id FK
        uuid event_id FK
        uuid order_id FK
        varchar type
        numeric amount
        timestamptz created_at
        uuid payout_id FK
    }
    password_reset_tokens {
        uuid id PK
        uuid user_id FK
        bytea token_hash UK
        timestamptz created_at
        timestamptz expires_at
        timestamptz used_at
        timestamptz invalidated_at
    }
    payments {
        uuid id PK
        uuid order_id FK
        varchar status
        varchar method
        numeric amount
        varchar provider_reference
        timestamptz approved_at
        timestamptz created_at
        timestamptz updated_at
        timestamptz refunded_at
        varchar refund_reference
    }
    payout_accounts {
        uuid organizer_id PK, FK
        varchar document_type
        text document
        varchar holder_name
        varchar pix_key_type
        text pix_key
        timestamptz key_changed_at
        timestamptz created_at
        timestamptz updated_at
        bigint version
    }
    payout_blocks {
        uuid organizer_id PK, FK
        varchar reason
        uuid blocked_by FK
        timestamptz blocked_at
        bigint version
    }
    payouts {
        uuid id PK
        uuid organizer_id FK
        numeric amount
        varchar status
        varchar idempotency_key
        varchar document_type
        text document
        varchar holder_name
        varchar pix_key_type
        text pix_key
        varchar transfer_reference
        varchar failure_reason
        timestamptz requested_at
        timestamptz processing_started_at
        timestamptz finished_at
        timestamptz updated_at
        bigint version
        varchar rejection_reason
        uuid reviewed_by FK
        timestamptz reviewed_at
    }
    refresh_tokens {
        uuid id PK
        uuid session_id FK
        bytea token_hash UK
        timestamptz created_at
        timestamptz expires_at
        timestamptz used_at
        uuid replaced_by FK
        timestamptz revoked_at
    }
    ticket_transfers {
        uuid id PK
        uuid ticket_id FK
        uuid from_user_id FK
        uuid to_user_id FK
        timestamptz transferred_at
    }
    ticket_type_buyer_counts {
        uuid ticket_type_id PK, FK
        uuid user_id PK, FK
        int quantity
    }
    ticket_types {
        uuid id PK
        uuid event_id FK
        varchar name
        varchar description
        numeric price
        int quantity_total
        int quantity_sold
        int max_per_order
        boolean active
        timestamptz created_at
        timestamptz updated_at
        int max_per_buyer
    }
    tickets {
        uuid id PK
        varchar code UK
        uuid order_id FK
        uuid order_item_id FK
        uuid ticket_type_id FK
        uuid owner_id FK
        varchar status
        timestamptz used_at
        timestamptz created_at
        timestamptz updated_at
        int transfer_count
    }
    users {
        uuid id PK
        varchar role
        varchar name
        varchar email UK
        varchar password
        timestamptz created_at
        timestamptz updated_at
        varchar avatar_url
        timestamptz deleted_at
        timestamptz suspended_at
        varchar suspension_reason
        uuid suspended_by FK
        varchar language
        varchar google_subject UK
    }

```

## 3. Regras que o próprio banco garante

Algumas regras não podem depender só da aplicação: um script rodado direto no banco, ou um bug no código, não pode deixar os dados inconsistentes. Essas ficam no PostgreSQL.

| Tipo | Quantidade | Exemplos |
| --- | --- | --- |
| Chave estrangeira | 34 | Todo ingresso pertence a um pedido, a um item do pedido, a um lote e a um dono. Desde a V29, todas têm índice (seção 5). |
| CHECK | 60 | Status e enums só aceitam os valores previstos. O estoque nunca passa do total (`ck_ticket_types_capacity`). Na suspensão de conta, `suspended_at`, `suspension_reason` e `suspended_by` são preenchidos juntos ou ficam todos vazios. |
| Índice único parcial | 2 | No máximo um pagamento aprovado por pedido (`uk_payments_order_approved`) e no máximo um saque em andamento por organizador (`uk_payouts_organizer_in_progress`). |
| Trigger | 7 | Extrato, transferências e auditoria recusam `UPDATE`, `DELETE` e `TRUNCATE`, então o histórico não pode ser reescrito. Cupom já usado não pode ser apagado nem ter o desconto alterado (`protect_used_coupon`). |

## 4. Concorrência: transações e travas

Com várias pessoas comprando ao mesmo tempo, duas transações podem ler o mesmo dado antes de qualquer uma gravar. O projeto evita isso de três formas: `UPDATE` condicional, trava de linha (`SELECT ... FOR UPDATE`, ou `PESSIMISTIC_WRITE` no JPA) e versão otimista (`@Version`).

| Situação | Como o problema é evitado |
| --- | --- |
| Dois compradores disputando os últimos ingressos de um lote | O estoque é reservado com um `UPDATE` que só soma se `quantity_sold + quantidade <= quantity_total` (`TicketTypeRepository`). Se a condição falha, nenhuma linha muda e a compra é recusada. O CHECK `ck_ticket_types_capacity` é a última barreira. |
| Duas compras disputando o último uso de um cupom | Mesmo padrão do estoque: o uso é contado com um `UPDATE` que só soma se `uses_count < max_uses` (`CouponRedemptions.redeem`), e o CHECK `uses_count <= max_uses` protege no banco. |
| Organizador editando ou apagando um cupom enquanto ele é usado | O cupom é lido com trava de escrita (`CouponRepository.findForUpdate`), e a trigger `protect_used_coupon` impede mudar o desconto de um cupom já usado. |
| Conta suspensa enquanto o usuário tem pedidos pendentes | Os pedidos `PENDING` do usuário são travados com `FOR UPDATE` e cancelados na mesma transação da suspensão (`OrderRepository.lockPendingIdsByUserId`). |
| O mesmo refresh token ou link de recuperação usado duas vezes ao mesmo tempo | O token é lido com trava de escrita, então só a primeira requisição consegue usá-lo. |
| Dois saques do mesmo organizador ao mesmo tempo | A conta de recebimento é travada (`PayoutAccountRepository.findForUpdate`), e o índice único parcial impede um segundo saque em andamento. |
| Evento cancelado enquanto um ingresso é transferido | O evento é lido com trava compartilhada (`EventRepository.findForShareById`), que segura o cancelamento até a transferência terminar. |
| Duas atualizações da mesma linha a partir de leituras antigas | Coluna `version` em `orders`, `payouts`, `payout_accounts` e `payout_blocks`. Quem gravar com uma versão antiga recebe erro, em vez de sobrescrever a outra gravação. |

## 5. Índices

O PostgreSQL cria índice automaticamente para chave primária e para `UNIQUE`, mas não para chave estrangeira. Sem esse índice, toda busca pela coluna, e toda checagem que o banco faz quando a linha referenciada é apagada, precisa ler a tabela inteira.

A V29 (`V29__add_missing_foreign_key_indexes.sql`) criou índice para as 7 chaves estrangeiras que ainda estavam sem:

| Tabela | Coluna | Índice |
| --- | --- | --- |
| `refresh_tokens` | `replaced_by` | Parcial (`WHERE replaced_by IS NOT NULL`) |
| `tickets` | `order_item_id` | Normal |
| `ticket_transfers` | `from_user_id` | Normal |
| `ticket_transfers` | `to_user_id` | Normal |
| `payout_blocks` | `blocked_by` | Normal |
| `users` | `suspended_by` | Parcial (`WHERE suspended_by IS NOT NULL`) |
| `payouts` | `reviewed_by` | Parcial (`WHERE reviewed_by IS NOT NULL`) |

O caso que mais pesava era a limpeza diária de sessões (`AuthSessionCleanupJob`). Ao apagar uma sessão, o banco apaga em cascata os refresh tokens dela, e cada token apagado apaga em cascata o token que o substituiu. Sem índice em `replaced_by`, cada uma dessas exclusões lia a tabela `refresh_tokens` inteira.

Medição local, com 5.000 sessões expiradas e 25.000 refresh tokens, apagando um lote de 500 sessões (o tamanho de lote do job):

| | Tempo do lote |
| --- | --- |
| Antes da V29 | 3.427 ms |
| Depois da V29 | 13 ms |

Nas colunas que ficam vazias na maior parte das linhas (`replaced_by`, `suspended_by` e `reviewed_by`), o índice é parcial: guarda só as linhas preenchidas, então fica menor, e continua servindo para as buscas por valor, já que uma comparação com `=` nunca é verdadeira para `NULL`.

Para conferir se alguma chave estrangeira nova ficou sem índice, rode no banco:

```sql
SELECT c.conrelid::regclass AS tabela,
       string_agg(a.attname, ', ' ORDER BY x.n) AS colunas,
       c.confrelid::regclass AS referencia
FROM pg_constraint c
CROSS JOIN LATERAL unnest(c.conkey) WITH ORDINALITY AS x(attnum, n)
JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = x.attnum
WHERE c.contype = 'f'
  AND NOT EXISTS (
    SELECT 1 FROM pg_index i
    WHERE i.indrelid = c.conrelid
      AND (i.indkey::int2[])[0:array_length(c.conkey, 1) - 1] @> c.conkey
      AND (i.indkey::int2[])[0:array_length(c.conkey, 1) - 1] <@ c.conkey)
GROUP BY c.conrelid, c.confrelid, c.conname
ORDER BY 1, 2;
```

Se a consulta não devolver nenhuma linha, toda chave estrangeira tem um índice que começa pelas colunas dela.

## 6. Convenções para novas migrations

- O nome segue `VNN__descricao_em_snake_case.sql`, com a próxima versão livre (hoje, V30).
- Migration aplicada nunca é editada. O Flyway guarda o checksum de cada arquivo, e a aplicação não sobe se um arquivo já aplicado mudar. Correção entra numa versão nova.
- Toda chave estrangeira nova vem com índice na mesma migration.
- Ids são `UUID`, dinheiro é `NUMERIC(10,2)`, datas são `TIMESTAMPTZ` e status e enums são `VARCHAR` protegidos por CHECK.
- O Hibernate só valida o esquema (`spring.jpa.hibernate.ddl-auto=validate`). Uma coluna nova precisa estar numa migration antes de aparecer na entidade, senão a aplicação não inicia.

Para subir o banco localmente, siga a seção de execução do README: `docker compose up -d` sobe só o PostgreSQL, e a API aplica as migrations quando inicia.
