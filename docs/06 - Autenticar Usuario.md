
# Ticketfy — Caso de Uso UC02

## UC02 — Autenticar usuário

**Versão:** 1.0  
**Requisitos relacionados:** RF02 e RF03 (parcial)  
**Prioridade:** Alta

## 0. Análise do contexto e premissas

O caso de uso UC02 descreve o processo de autenticação dos usuários no sistema Ticketfy.

A autenticação permite que clientes, organizadores e administradores acessem o sistema utilizando e-mail e senha.

Após a validação das credenciais, o sistema fornece um token de acesso para as requisições seguintes. O controle das permissões é realizado de acordo com o perfil do usuário.

Os perfis considerados pelo sistema são:

- `USER`: comprador.
- `ORGANIZER`: organizador.
- `ADMIN`: administrador.

A autenticação confirma a identidade do usuário. Já o controle de acesso determina quais operações podem ser realizadas pelo perfil autenticado.

## 1. Objetivo

Permitir que usuários cadastrados realizem autenticação no sistema Ticketfy por meio de e-mail e senha, garantindo que somente contas autorizadas possam iniciar ou renovar uma sessão.

## 2. Atores

**Ator principal:** Cliente, Organizador ou Administrador.

**Ator secundário:** Sistema Ticketfy.

## 3. Pré-condições

- O usuário deve possuir uma conta cadastrada.
- O usuário deve informar e-mail e senha.
- A conta não pode estar excluída ou suspensa.

## 4. Pós-condições

**Em caso de sucesso:**

- O usuário é autenticado.
- O sistema fornece um access token com validade de 10 minutos.
- O refresh token é armazenado em cookie `HttpOnly`.
- O usuário pode realizar requisições aos endpoints protegidos, respeitando as permissões do seu perfil.

**Em caso de falha:**

- A autenticação é recusada.
- Nenhuma nova sessão autenticada é criada.
- O sistema não fornece um token de acesso válido.

## 5. Fluxo principal

1. O usuário acessa a funcionalidade de login.
2. O sistema disponibiliza os campos de e-mail e senha.
3. O usuário informa suas credenciais.
4. O sistema recebe os dados enviados.
5. O sistema verifica se o e-mail e a senha correspondem a uma conta cadastrada.
6. O sistema verifica se a conta não está excluída nem suspensa.
7. O sistema identifica o perfil associado à conta.
8. O sistema gera um access token com validade de 10 minutos.
9. O sistema grava o refresh token em cookie `HttpOnly`.
10. O sistema retorna o resultado da autenticação e permite que o usuário realize requisições autenticadas.

## 6. Fluxos alternativos e exceções

### FA01 — Credenciais incorretas

1. O usuário informa e-mail ou senha incorretos.
2. O sistema identifica que as credenciais não são válidas.
3. O sistema recusa a autenticação.
4. O sistema retorna uma mensagem de erro sem indicar qual campo está incorreto.

### FA02 — Conta excluída

1. O usuário tenta realizar a autenticação.
2. O sistema identifica que a conta foi excluída.
3. O sistema recusa a autenticação.

### FA03 — Conta suspensa

1. O usuário tenta realizar a autenticação.
2. O sistema identifica que a conta está suspensa.
3. O sistema recusa a autenticação.

### FA04 — Token ausente, inválido ou expirado

1. O usuário tenta acessar um endpoint protegido.
2. O sistema verifica o token apresentado.
3. O sistema identifica que o token está ausente, inválido ou expirado, ou que a sessão foi revogada.
4. O sistema recusa a requisição.

### FA05 — Perfil sem permissão

1. O usuário autenticado tenta executar uma operação não permitida ao seu perfil.
2. O sistema verifica as permissões associadas ao perfil.
3. O sistema recusa a operação e retorna uma resposta de acesso negado.

### FA06 — Acesso a recurso de outro usuário

1. O usuário autenticado tenta acessar um pedido ou ingresso pertencente a outra conta.
2. O sistema verifica a propriedade do recurso.
3. O sistema recusa o acesso.
4. Quando se tratar de consulta a um pedido de outro cliente, o sistema retorna 404, sem revelar a existência do pedido.

## 7. Regras de negócio

- **RN02:** Cada usuário possui um único perfil: `USER`, `ORGANIZER` ou `ADMIN`.
- **RN03:** Apenas contas não excluídas e não suspensas podem se autenticar. A exclusão anonimiza a conta e não apaga o histórico. A suspensão revoga todas as sessões imediatamente e é desfeita pela reativação. Uma conta suspensa não pode ser excluída pelo próprio usuário.
- **RN04:** O organizador só pode gerenciar, consultar vendas e validar ingressos dos eventos que criou. O administrador pode agir sobre qualquer evento.
- **RN05:** O cliente só pode consultar, cancelar e reembolsar os próprios pedidos, além de consultar e transferir os ingressos que possui.
- **RN06:** Apenas o administrador pode suspender e reativar contas, sempre com motivo, e nunca a própria conta nem a de outro administrador. O administrador também pode bloquear e desbloquear os saques de um organizador.

## 8. Requisitos funcionais relacionados

### RF02 — Autenticação

O sistema deve autenticar o usuário por e-mail e senha e fornecer um token de acesso para as requisições seguintes.

**Endpoints relacionados:**

- `POST /auth/login`
- `POST /auth/refresh`
- `POST /auth/logout`
- `POST /auth/logout-all`

### RF03 — Controle de acesso por perfil

O sistema deve restringir cada operação ao perfil autorizado a executá-la.

O controle de acesso também deve verificar a propriedade dos recursos, impedindo que usuários acessem informações e operações pertencentes a outras contas.

**Observação:** Este caso de uso contempla apenas a parte do RF03 relacionada à autorização após a autenticação. As regras específicas de cada operação são aplicadas nos respectivos casos de uso.

## 9. Critérios de aceite

1. O sistema deve permitir autenticação com e-mail e senha válidos.
2. O sistema deve recusar credenciais incorretas sem indicar qual campo está errado.
3. Contas excluídas não podem realizar autenticação.
4. Contas suspensas não podem realizar autenticação.
5. O access token deve possuir validade de 10 minutos.
6. O refresh token deve ser armazenado em cookie `HttpOnly`.
7. O sistema deve recusar requisições a endpoints protegidos sem token válido.
8. O sistema deve recusar requisições com sessão revogada ou vencida.
9. O sistema deve respeitar as permissões associadas ao perfil do usuário.
10. O sistema deve impedir que usuários acessem pedidos ou ingressos pertencentes a outras contas.

## 10. Limites de escopo

Este caso de uso contempla a autenticação dos usuários e o controle de acesso relacionado aos requisitos RF02 e RF03.

As funcionalidades de gerenciamento de sessões e alteração de senha, incluindo encerramento de sessões e troca de senha, são tratadas separadamente pelo RF24.

As operações específicas de clientes, organizadores e administradores devem ser detalhadas nos respectivos casos de uso, sem duplicar suas regras neste documento.
