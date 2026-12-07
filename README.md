# YourHub 360 - A Centralized Enterprise Management System

**Multi-tenant, multi-industry business management for retail MSMEs** — branches, workforce, inventory,
billing, expenses, logistics, real-time operations, statistical AI insights and professional reports in one platform.

Built with **Spring Boot 3.1.5 + MySQL 8 + React 18**. Existing architecture, pages and design language are preserved;
the platform has been extended into a fully interconnected, organization-isolated demonstration application.

---

## Demo organizations

Seven independent businesses are seeded in the same database, each with its own branches, users, products,
inventory, suppliers, sales history, expenses, tasks, attendance, shifts and logistics:

| # | Business | Category | City |
|---|---|---|---|
| 1 | Hello World Bakery | Bakery | Chennai |
| 2 | Spice Garden | Restaurant | Coimbatore |
| 3 | FreshMart | Supermarket | Bengaluru |
| 4 | Urban Threads | Textile & Clothing | Chennai |
| 5 | Brew & Bean | Cafe | Hyderabad |
| 6 | City Electronics | Electronics Retail | Mumbai |
| 7 | Green Basket | Grocery Store | Pune |

Every business has **1 owner, 2 branch admins and 6 workers**, each assigned to a branch, with unique emails,
employee IDs, BCrypt-hashed passwords and role-appropriate designations.

**Demo password: `Demo@123`** — full account list in [`DEMO_CREDENTIALS.md`](DEMO_CREDENTIALS.md).

> The seeder is idempotent and never duplicates organizations or overwrites existing history.
> A pre-existing `FreshBake Foods` organization (from the original seed) is left untouched.

---

## Technology stack

**Backend:** Java 17, Spring Boot 3.1.5, Spring Security + JWT, Spring Data JPA/Hibernate, MySQL 8,
raw Spring WebSocket, Maven.
**Frontend:** React 18 (Create React App), React Router 6, Axios, Recharts.

## Project structure

```
SEMS_APP/
├── backend/
│   └── src/main/java/com/sems/
│       ├── config/        # security, WebSocket, demo seeder
│       ├── controller/    # REST APIs
│       ├── entity/        # JPA entities
│       ├── repository/    # Spring Data repositories
│       ├── security/      # JWT + AccessControlService (tenant isolation)
│       ├── service/       # business logic, dashboards, insights, reports
│       └── realtime/      # authenticated WebSocket hub
├── frontend/src/
│   ├── components/        # AppShell and shared UI
│   ├── context/           # AuthContext, RealtimeContext
│   ├── pages/             # dashboards, operations, insights, reports
│   └── services/api.js    # API client
├── database/
│   ├── sems_schema.sql            # base schema
│   ├── migration_v2.sql           # username / branch / category fields
│   └── migration_v3_multitenant.sql  # tasks workflow, suppliers, inventory/product fields, indexes
├── DEMO_CREDENTIALS.md
├── SETUP_AND_DEPLOYMENT.md
└── README.md
```

---

## Quick start

### Prerequisites

- Java 17+, Maven 3.6+
- Node.js 18+
- MySQL 8+

### 1. Database

```sql
CREATE DATABASE sems_db;
```

Apply the base schema and migrations (or let Hibernate create/update the schema):

```bash
mysql -u root -p < database/sems_schema.sql
mysql -u root -p < database/migration_v2.sql
mysql -u root -p < database/migration_v3_multitenant.sql
```

### 2. Backend configuration

Configuration is environment-driven (`backend/src/main/resources/application.properties`):

| Variable | Default | Purpose |
|---|---|---|
| `DATABASE_URL` | `jdbc:mysql://localhost:3306/sems_db?...` | JDBC URL |
| `DATABASE_USERNAME` | `root` | DB user |
| `DATABASE_PASSWORD` | *(empty)* | DB password — always set this |
| `JWT_SECRET` | dev-only default | HS512 signing key (override in production) |
| `PORT` | `8080` | HTTP port |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:3000,http://localhost:5173` | Allowed SPA origins |
| `SEMS_DEMO_SEED` | `true` | Set `false` to disable demo seeding |

### 3. Run backend

```bash
cd backend
mvn spring-boot:run
```

API: `http://localhost:8080/api` · WebSocket: `ws://localhost:8080/ws?token=<JWT>`

On first start the demo seeder creates the seven businesses with ~90 days of deterministic operational data.
Set `SEMS_DEMO_SEED=false` (or `sems.demo.seed=false`) to skip seeding.

### 4. Run frontend

```bash
cd frontend
npm install
npm start
```

Frontend: `http://localhost:3000`. Override the API base with `REACT_APP_API_URL` (default `http://localhost:8080/api`);
the WebSocket endpoint is derived from it at `/ws`.

---

## What the platform does

### Multi-tenant isolation (backend-enforced)

`AccessControlService` derives the organization, branch and worker scope from the JWT principal on every request:

- **Owner** — any branch of their own organization only. Cross-organization branch IDs are rejected.
- **Admin** — pinned to their assigned branch; a different `branchId` in the request is rejected.
- **Worker** — own branch, own tasks/attendance/shift only; cannot touch another worker's records.

Controllers never trust client-supplied `organizationId`, `branchId`, `workerId`, task or bill IDs without this check.

### Interconnected workflows

- **Tasks** — create/assign/reassign, accept → in-progress → complete, progress %, completion notes,
  status history, overdue sweep, notifications and real-time events. Workers cannot change priority, assignment or others' tasks.
- **Attendance** — worker check-in/check-out, late detection from shift start, duplicate prevention,
  admin status correction, branch and monthly views; feeds admin/owner dashboards.
- **Shifts** — morning/afternoon/evening/night assignment per worker with conflict validation.
- **Inventory** — stock add/remove/adjust/purchase, min/max levels, expiry, batch, supplier, valuation,
  immutable `inventory_transactions` ledger, low/critical alerts.
- **Billing & sales** — transactional bill + bill items + sales records + stock deduction + ledger entry +
  revenue analytics + notifications in one transaction. Bill deletion reverses stock with compensating transactions.
- **Expenses** — categorized, branch-scoped, dated, with trend analytics.
- **Logistics** — supplier/branch shipments with status, expected/actual dates, pending/delayed tracking.
- **Notifications** — role-targeted task, stock, sales, attendance, delivery and anomaly events.

### Real-time

Authenticated raw WebSocket at `/ws?token=<JWT>` (no extra browser dependency, works with the existing CRA build).
Events are addressed only to authorized users of the relevant organization/branch. The frontend reconnects
automatically and falls back to periodic API refresh; the database remains the source of truth.

### AI Insights (transparent statistics, not ML)

`InsightsService` computes from real records:

- Sales: daily/weekly/monthly revenue, growth, top/low products, peak periods, branch comparison.
- Inventory: consumption rate, days-to-depletion, reorder suggestions, fast/slow/overstocked, expiry risk.
- Workforce: completion rates, average completion time, attendance, late arrivals, overdue tasks by branch.
- Expenses: category trends, month-over-month increases, share of revenue.
- Anomalies: sales drops, discount patterns, rapid depletion, expense spikes, delayed logistics — with severity,
  branch, supporting data, recommended action and review status.
- Explicit **insufficient-data** messages and clear "actual vs forecast" labelling.

### Reports

Daily/monthly sales, revenue, expense, profitability, inventory, low-stock, attendance, worker productivity,
task completion and logistics — with date/branch/category filters, summary cards, charts, tables and CSV export
(UTF-8 BOM so ₹ renders correctly in Excel). PDF export uses the browser print dialog.

### Role dashboards

- **Owner** — revenue, expenses, estimated gross profit, branches, employees, sales, pending tasks, low stock,
  revenue/expense trend, branch comparison, product performance, alerts, inventory/attendance summaries,
  date and branch filters.
- **Admin** — today/month sales, expenses, inventory, low/critical stock, workers present, pending/completed/overdue tasks,
  worker performance, shift allocation, recent bills, delivery tracking, worker issues, notifications.
- **Worker** — own tasks with actions, attendance check-in/out, assigned shift, working hours, task history,
  notifications — no organization financial data or other workers' private records.

---

## Security notes

- BCrypt password hashing; JWT authentication; role-based authorization.
- No plaintext admin passwords in dashboard payloads. Password reset returns a one-time temporary credential
  and sets `mustChangePassword`; the UI never displays stored passwords.
- Input validation, JPA parameter binding (SQL-injection safe), centralized error handling.
- Dashboard credentials (e.g. `Demo@123`) exist only in the database and documentation — never in frontend code.
- Set `DATABASE_PASSWORD`, `JWT_SECRET` and `SEMS_DEMO_SEED=false` before any real deployment.

## Tests

```bash
cd backend
mvn test
```

Covers tenant isolation (`AccessControlServiceTest`) and the end-to-end restaurant workflow
(owner telemetry → admin → worker → order → inventory deduction → issue reporting).

## Database migrations

- `database/migration_v2.sql` — username, password-change flag, branch code/location/category.
- `database/migration_v3_multitenant.sql` — task workflow columns and history, supplier master, inventory
  max/expiry/batch/supplier/purchase price, product SKU/barcode/brand/variant/warranty, reporting indexes.
  Guarded by `information_schema` checks, so re-running is safe.

Hibernate `ddl-auto=update` keeps existing data and adds new columns automatically for development.

## Documentation

- [`DEMO_CREDENTIALS.md`](DEMO_CREDENTIALS.md) — every demo account per business, branch and role.
- [`SETUP_AND_DEPLOYMENT.md`](SETUP_AND_DEPLOYMENT.md) — local setup, seeding, verification scripts and deployment checklist.

## Limitations

- Insights are statistical/rule-based, not a trained ML model; forecasts are clearly labelled.
- PDF export uses the browser print dialog rather than a server-side PDF renderer.
- Demo credentials must never be enabled in a production environment.
