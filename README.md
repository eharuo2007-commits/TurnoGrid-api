# rh-escalas-core (Turnogrid)

Sistema de **Gestão e Escalonamento de Turnos para RH**, projetado para empresas que gerenciam tanto colaboradores administrativos em jornadas padrão quanto equipes operacionais e de plantão.

---

## 1. Stack e Arquitetura

- **Backend:** Java 17+ com Spring Boot 3.5 (Spring Web, Spring Data JPA, Spring Validation, Spring Security com RBAC).
- **Banco de Dados:**
  - **Desenvolvimento / Testes:** H2 em memória (modo compatível com PostgreSQL).
  - **Produção:** PostgreSQL pronto via `application-prod.properties` + migrações **Flyway** (`V1__init.sql`).
- **Frontend:** Interface web responsiva em HTML5, CSS3 e JavaScript puro (servida de `src/main/resources/static/`), com modo claro/escuro e grade de calendário mensal/semanal.
- **Testes:** JUnit 5 + Mockito cobrindo geração de escalas, feriados, sobreposição, interjornada, cobertura mínima e trocas.
- **Segurança & Boas Práticas:**
  - Sem segredos hardcoded (tudo parametrizado via variáveis de ambiente).
  - Tratamento global de exceções (`@ControllerAdvice` em `GlobalExceptionHandler`).
  - Logs imutáveis de auditoria (`audit_logs`) para criação, edição, exclusão e aprovação de trocas.

### Estrutura de Pastas

```text
├── pom.xml
├── README.md
└── src/
    ├── main/
    │   ├── java/com/turnogrid/escalas/
    │   │   ├── RhEscalasApplication.java
    │   │   ├── config/          # SecurityConfig, AppProperties, GlobalExceptionHandler, SeedPasswordInitializer
    │   │   ├── controller/      # Endpoints REST (Auth, Departments, Employees, Templates, Holidays, Schedules, Swaps, Dashboard, Audit)
    │   │   ├── domain/          # Entidades JPA e enums
    │   │   ├── dto/             # Records de resposta e validação
    │   │   ├── exception/       # BusinessRuleException, ResourceNotFoundException
    │   │   ├── repository/      # Spring Data JPA Repositories
    │   │   └── service/         # Geração, Validação, Trocas, Dashboard, Auditoria e Exportação CSV
    │   └── resources/
    │       ├── application.properties
    │       ├── application-prod.properties
    │       ├── db/migration/V1__init.sql
    │       └── static/          # Interface web (index.html, css/styles.css, js/app.js)
    └── test/
        ├── java/com/turnogrid/escalas/service/
        │   ├── ScheduleGenerationServiceTest.java
        │   └── ScheduleValidationServiceTest.java
        └── resources/application-test.properties
```

---

## 2. Perfis de Acesso (RBAC)

| Perfil | Permissões |
|---|---|
| **ADMIN / RH** | Acesso total: departamentos, modelos de escala, colaboradores, feriados, geração/edição de escalas, aprovação de trocas, exportação CSV e auditoria. |
| **GESTOR** | Visualiza/gerencia apenas o próprio departamento, registra ausências/atestados e aprova/recusa trocas da sua equipe. |
| **COLABORADOR** | Visualiza apenas a própria escala, carga horária prevista e solicita trocas de turno. |

### Contas de Demonstração (perfil dev/local)

Em ambientes não-`prod`, o `SeedPasswordInitializer` codifica em BCrypt os usuários de exemplo criados pelo Flyway (`V1__init.sql`) utilizando a variável de ambiente `APP_SEED_PASSWORD` (padrão local: `Demo@1234`).

- **ADMIN / RH:** `admin@turnogrid.local`
- **GESTOR (Plantão):** `gestor.plantao@turnogrid.local`
- **GESTOR (Operacional):** `gestor.op@turnogrid.local`
- **COLABORADOR:** `diego@turnogrid.local`

---

## 3. Modelos de Escala Suportados

1. **5x2 (`FIXA_SEMANAL`):** Segunda a sexta trabalhados; sábado e domingo de folga (ex.: `08:00–17:48`).
2. **6x1 (`FIXA_SEMANAL`):** 6 dias trabalhados e 1 folga fixa/rotativa, garantindo ao menos **1 domingo de folga no mês** (controlável via `REQUIRE_SUNDAY_OFF_6X1`).
3. **12x36 (`PLANTAO_12X36`):** 12h de trabalho por 36h de descanso, com flag `noturno` e alternância par/ímpar a partir de `data_inicio`.
4. **Personalizada N×M (`CICLO_NM`):** Permite ao RH criar ciclos customizados (ex.: 4x2, 5x1, 24x72) definindo dias de trabalho, dias de folga, entrada, saída, intervalo e turno noturno.

---

## 4. Regras de Negócio e Motor de Validação

1. **Sobreposição de horário (`SHIFT_OVERLAP`):** Bloqueia o salvamento se o colaborador já possuir turno `PREVISTO` cuja janela `[início, fim)` intercepte o novo turno (incluindo turnos que viram a meia-noite).
2. **Interjornada mínima (`INTERJORNADA_MINIMA`):** Alerta (e bloqueia solicitações de troca) quando o descanso entre o fim de um turno e o início do próximo for inferior a `MIN_REST_HOURS` (padrão: `11` horas).
3. **Cobertura mínima:** Compara a quantidade de colaboradores `PREVISTO` por dia contra `departments.minimo_por_turno` e destaca em **vermelho** os dias com descobertura na grade.
4. **Feriados e exceções:** Departamentos com `opera_em_feriado = false` recebem status `FERIADO` automaticamente. Regeração mensal preserva exceções manuais (`FERIAS`, `ATESTADO`, ajustes `MANUAL`).
5. **Troca de turno:** Simula a troca entre os dois colaboradores e valida sobreposição e interjornada antes de registrar a solicitação `PENDENTE` para aprovação.
6. **Auditoria imutável (`audit_logs`):** Toda operação de criação, atualização, exclusão, geração de escala e decisão de troca é registrada com ator, data/hora, valor anterior e novo valor.

---

## 5. Principais Endpoints REST

| Método | Rota | Descrição | Acesso |
|---|---|---|---|
| `POST` | `/api/auth/login` | Autentica usuário (sessão) | Público |
| `GET` | `/api/auth/me` | Dados do usuário logado | Autenticado |
| `POST` | `/api/auth/logout` | Encerra sessão | Público |
| `GET/POST/PUT/DELETE` | `/api/departments` | CRUD de Departamentos | GET: todos / escrita: ADMIN |
| `GET/POST/PUT/DELETE` | `/api/employees` | CRUD de Colaboradores + atribuição de modelo | GET: escopo por perfil / escrita: ADMIN |
| `POST` | `/api/employees/{id}/assign-template` | Atribui modelo de escala | ADMIN |
| `GET/POST/PUT/DELETE` | `/api/shift-templates` | CRUD de Modelos de Escala | GET: todos / escrita: ADMIN |
| `GET/POST/PUT/DELETE` | `/api/holidays` | CRUD de Feriados | GET: todos / escrita: ADMIN |
| `POST` | `/api/holidays/import?year=2027` | Importa feriados nacionais (BrasilAPI + fallback local) | ADMIN |
| `POST` | `/api/schedules/generate?departmentId=&year=&month=` | Gera escala mensal automaticamente | ADMIN / GESTOR (dept.) |
| `GET` | `/api/schedules?year=&month=&departmentId=` | Matriz, alertas e resumo de horas | Escopo por perfil |
| `POST/PUT/DELETE` | `/api/schedules/shifts` | Cria/edita/exclui turno ou exceção | ADMIN / GESTOR (dept.) |
| `GET` | `/api/schedules/export/csv?year=&month=&departmentId=` | Exporta CSV (UTF-8 BOM, separador `;`) | ADMIN / GESTOR |
| `GET/POST` | `/api/swaps` | Lista e solicita trocas de turno | Autenticado |
| `POST` | `/api/swaps/{id}/approve` / `/reject` | Aprova ou recusa troca | ADMIN / GESTOR (dept.) |
| `GET` | `/api/dashboard/kpis?year=&month=&departmentId=` | KPIs de RH | Autenticado |
| `GET` | `/api/audit-logs` | Lista logs imutáveis de auditoria | ADMIN |

---

## 6. Como Executar

### Desenvolvimento (H2)

```bash
mvn spring-boot:run
```

Acesse: `http://localhost:8080`
Console H2: `http://localhost:8080/h2-console` (JDBC URL: `jdbc:h2:mem:rhescalas`)

### Produção (PostgreSQL)

Configure as variáveis de ambiente:

```bash
export DATABASE_URL=jdbc:postgresql://localhost:5432/rhescalas
export DATABASE_USERNAME=seu_usuario
export DATABASE_PASSWORD=sua_senha
export MIN_REST_HOURS=11
export REQUIRE_SUNDAY_OFF_6X1=true
export ALLOWED_ORIGINS=https://seu-dominio.com

mvn spring-boot:run -Dspring-boot.run.profiles=prod
```

### Executar Testes Unitários

```bash
mvn test
```
