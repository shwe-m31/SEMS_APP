# YourHub 360

**An Integrated Enterprise Management Platform for Multi-Branch Retail Operations.**

---

## 1. Project Introduction

**YourHub 360** (built on the SEMS codebase) is a multi-tenant, multi-branch enterprise management platform designed to coordinate retail business operations across multiple branches. It unifies workforce administration, inventory control, point-of-sale billing, expense tracking, logistics, real-time notifications, business reports, statistical business intelligence, and Tribuo-powered sales forecasting in a single web application.

The platform connects three operational tiers under strict organization-level isolation:
- **Business Owners** oversee all branches in their organization, manage admins and workers, monitor consolidated financials, and trigger ML model training.
- **Branch Admins** manage day-to-day operations, staff, tasks, shifts, billing, expenses, and stock within their assigned branch.
- **Workers** view their assigned tasks, check in/out for attendance, check their shift schedules, update operational records, and receive real-time notifications.

---

## 2. Core Features

- **Role-Based Dashboards**: Dedicated Owner, Admin, and Worker consoles displaying KPI summaries, revenue/expense trends, branch comparisons, low-stock alerts, and pending tasks.
- **Branch Management**: Create, update, and monitor branches with branch codes, locations, and categories (`OWNER`).
- **Admin Management**: Provision and manage branch administrators with one-time temporary password resets (`OWNER`).
- **Worker Management**: Add, update, and manage branch staff, employee IDs, and designations (`OWNER`, `ADMIN`).
- **Task Management**: Assign and reassign tasks, track status transitions (`PENDING` → `ACCEPTED` → `IN_PROGRESS` → `COMPLETED`), progress percentages, completion notes, status history, and overdue detection.
- **Attendance Management**: Worker check-in and check-out, shift-based late detection, duplicate check-in prevention, and admin status corrections.
- **Shift Management**: Assign morning, afternoon, evening, and night shifts per worker with conflict validation.
- **Inventory Management**: Track stock quantities, minimum/maximum thresholds, batch numbers, expiry dates, suppliers, valuations, low/critical stock alerts, and an immutable `inventory_transactions` ledger.
- **Billing and Sales**: Transactional bill creation that generates bill items, sales records, stock deductions, inventory ledger entries, and revenue updates in a single transaction (with compensating stock reversal on bill deletion).
- **Expense Management**: Categorized, branch-scoped, dated operating expense tracking and trend summaries.
- **Logistics Management**: Track supplier and branch shipments with dispatch/receive workflows, expected vs. actual delivery dates, and delay monitoring.
- **Real-Time Notifications**: Role-targeted alerts for tasks, stock levels, sales, attendance, deliveries, and operational anomalies.
- **AI Insights**: Statistical business intelligence (`InsightsService`) paired with Tribuo Random Forest daily sales forecasting (`SalesTrainingService` / `SalesPredictionService`).
- **Business Reports**: Filterable operational and financial reports with charts, tables, CSV export (UTF-8 BOM for ₹ currency compatibility in Excel), and browser print-to-PDF support.
- **Application Settings**: Account, organization, and display theme (light/dark) preferences.

---

## 3. Role-Based Access

Access control is enforced on the backend by `AccessControlService` using the authenticated JWT principal on every request:

| Role | Scope | Permissions & Restrictions |
|---|---|---|
| **OWNER** | Entire organization (all its branches) | Full read/write access across their organization's branches, admins, workers, financials, reports, AI insights, and ML model training (`POST /api/ai/ml/train`). Cross-organization IDs are rejected. |
| **ADMIN** | Single assigned branch | Manages workers, tasks, shifts, attendance, inventory, billing, expenses, logistics, reports, and AI insights for their assigned branch only. Requests targeting another branch are rejected. Cannot trigger ML training. |
| **WORKER** | Single assigned branch (own records) | Views own tasks, updates task progress/completion, checks in/out for attendance, views assigned shifts, views branch inventory/logistics, and receives notifications. Denied access to owner/admin financial, reporting, and AI/ML endpoints. |

---

## 4. AI Insights

YourHub 360 clearly separates **statistical/rule-based analysis** from **machine-learning predictions** and does **not** use LLMs, RAG, or generative AI.

### Statistical & Rule-Based Intelligence (`InsightsService`)
Computed directly from recorded MySQL data:
- **Sales Performance & Revenue Trends**: Daily/period revenue, growth percentage vs. prior period, top-selling and low-performing products, peak trading day, branch comparison, and a 7-day least-squares linear trend estimate (requires ≥ 14 days of history).
- **Inventory Consumption & Depletion**: 30-day average daily usage, estimated days to depletion, suggested reorder quantities, and expiry alerts.
- **Expense Trends**: Category-level spend vs. the previous period.
- **Workforce Productivity**: Task completion rates, overdue task counts, attendance rates, and late arrivals.
- **Operational Anomaly Detection**: Rule-based detection for sales drops, rapid stock depletion, expense spikes, and delayed logistics with severity and recommended actions.
- **Data Sufficiency Indicators**: Explicit insufficient-data notices whenever history is limited.

### Tribuo Machine Learning Sales Forecasting
- **Algorithm**: Random Forest Regression (`org.tribuo:tribuo-regression-tree`, Tribuo 4.3.2) trained on branch-level daily aggregated sales with lag, rolling average, weekday seasonality, and calendar features.
- **Evaluation & Safeguards**: Chronological train/validation split (no future-data leakage), evaluated using MAE, RMSE, WAPE, and Forecast Bias against a 7-day moving average baseline. Models are promoted and persisted as Protobuf `.tribuo` files only if they outperform or match the baseline.

---

## 5. Real-Time Architecture

- Authenticated raw Spring WebSocket endpoint at `/ws?token=<JWT>` (`RealtimeHub`).
- Events are routed only to authorized users within the matching organization/branch.
- The React frontend (`RealtimeContext`) automatically reconnects on disconnect and falls back to periodic REST API polling so the database remains the single source of truth.

---

## 6. Technology Stack

### Backend
- **Java 17**
- **Spring Boot 3.1.5** (Web, Security, Data JPA, Validation, WebSocket, Scheduling)
- **JWT Authentication** (`jjwt` 0.11.5)
- **Hibernate / Spring Data JPA**
- **MySQL 8** (`mysql-connector-j`)
- **Oracle Tribuo 4.3.2** (`tribuo-regression-tree`)
- **Maven**

### Frontend
- **React 18** (Create React App / `react-scripts`)
- **React Router 6**
- **Axios**
- **Recharts**

---

## 7. System Architecture

```mermaid
flowchart LR
    UI["React 18 SPA (Axios + Recharts)"] -->|"HTTPS / REST + JWT"| API["Spring Boot 3.1.5 API"]
    UI <-->|"WSS /ws?token=JWT"| WS["RealtimeHub (WebSocket)"]
    API --> SEC["Spring Security + AccessControlService"]
    SEC --> SVC["Business Services + InsightsService"]
    SEC --> ML["Tribuo ML Services (Train / Predict)"]
    SVC --> DB[("MySQL 8 (sems_db)")]
    ML --> DB
    ML --> ART["Protobuf Artifacts (.tribuo)"]
```

---

## 8. Project Structure

```text
SEMS_APP/
├── backend/
│   ├── pom.xml
│   └── src/main/java/com/sems/
│       ├── config/        # GlobalExceptionHandler, WebSocketConfig, DemoDataSeeder
│       ├── controller/    # REST controllers (Auth, Dashboard, Operations, Insights, MlForecast)
│       ├── dto/           # Request/response DTOs
│       ├── entity/        # JPA entities (Organization, Branch, Sales, MlModelMetadata, etc.)
│       ├── ml/            # Tribuo feature extraction, training, model management, prediction, scheduler
│       ├── realtime/      # Authenticated WebSocket hub
│       ├── repository/    # Spring Data JPA repositories
│       ├── security/      # JWT provider/filter, SecurityConfig, AccessControlService
│       └── service/       # Business logic, InsightsService, ReportsService, BillingService
├── database/
│   ├── sems_schema.sql
│   ├── migration_v2.sql
│   └── migration_v3_multitenant.sql
├── docs/
│   └── TRIBUO_ML_INTEGRATION.md
├── frontend/
│   ├── package.json
│   └── src/
│       ├── components/    # AppShell, BrandLogo, ProtectedRoute
│       ├── context/       # AuthContext, RealtimeContext, ThemeContext
│       ├── pages/         # Role dashboards, operations, AiInsights, Reports, Settings
│       └── services/      # Axios client and API modules (api.js)
├── DEMO_CREDENTIALS.md
├── SETUP_AND_DEPLOYMENT.md
└── README.md
```

---

## 9. Installation and Setup

### Prerequisites
- Java 17+
- Maven 3.6+
- Node.js 18+ and npm
- MySQL 8+

### 1. Database Setup
```sql
CREATE DATABASE sems_db;
```
Apply the schema and migrations (or allow Hibernate `ddl-auto=update` to initialize/update tables):
```bash
mysql -u root -p sems_db < database/sems_schema.sql
mysql -u root -p sems_db < database/migration_v2.sql
mysql -u root -p sems_db < database/migration_v3_multitenant.sql
```

### 2. Backend Configuration
Configured via `backend/src/main/resources/application.properties` and environment variables:

| Variable | Default | Purpose |
|---|---|---|
| `DATABASE_URL` | `jdbc:mysql://localhost:3306/sems_db?...` | MySQL JDBC URL |
| `DATABASE_USERNAME` | `root` | Database username |
| `DATABASE_PASSWORD` | *(dev default in properties)* | Database password (always override in production) |
| `JWT_SECRET` | *(dev default in properties)* | HS512 JWT signing secret (override in production) |
| `PORT` | `8080` | Backend HTTP port |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:3000,http://localhost:5173` | Allowed frontend origins |
| `SEMS_DEMO_SEED` | `true` | Set `false` to disable demo data seeding |
| `SEMS_ML_STORAGE_DIR` | `storage/ml-models` | Directory for Tribuo `.tribuo` model artifacts |
| `SEMS_ML_SCHEDULING_ENABLED` | `true` | Enable/disable weekly ML retraining scheduler |

### 3. Start Backend
```bash
cd backend
mvn spring-boot:run
```
Backend runs at `http://localhost:8080/api` (WebSocket at `ws://localhost:8080/ws?token=<JWT>`).

### 4. Start Frontend
```bash
cd frontend
npm install
npm start
```
Frontend runs at `http://localhost:3000` (configure `REACT_APP_API_URL` if targeting a non-default backend URL).

---

## 10. Demo Accounts

When `sems.demo.seed=true`, `DemoDataSeeder` idempotently seeds 7 sample retail businesses (each with 1 Owner, 2 Admins, 6 Workers, and ~90 days of operational history).

Refer to [`DEMO_CREDENTIALS.md`](DEMO_CREDENTIALS.md) for the full list of demo accounts and roles. Do not enable demo seeding in production.

---

## 11. Database and Data Management

- Base schema and incremental SQL scripts reside in `database/` (`sems_schema.sql`, `migration_v2.sql`, `migration_v3_multitenant.sql`).
- `migration_v3_multitenant.sql` uses `information_schema` guards so re-execution is safe.
- Hibernate `spring.jpa.hibernate.ddl-auto=update` is enabled for additive schema updates (such as `ml_model_metadata` and `ai_predictions` ML columns).
- `DemoDataSeeder` checks for existing organizations and bills before seeding so existing data is never overwritten.

---

## 12. Reports and Analytics

`ReportsController` and `Reports.js` provide daily/monthly sales, revenue, expenses, profitability, inventory, low-stock, attendance, worker productivity, task completion, and logistics reports with date-range and branch filters, summary cards, Recharts visualizations, tables, UTF-8 BOM CSV export, and browser print-to-PDF.

---

## 13. Security

- **Authentication**: Stateless JWT (`Bearer` token) with HS512 signing.
- **Password Security**: BCrypt hashing; admin/worker password resets issue a one-time temporary password and set `mustChangePassword`.
- **Tenant Isolation**: `AccessControlService` derives organization, branch, and worker scope from the authenticated principal on every request.
- **Input & Query Safety**: Bean validation (`spring-boot-starter-validation`), JPA parameterized queries, and centralized exception handling (`GlobalExceptionHandler`).

---

## 14. Limitations

- PDF report export relies on the browser print dialog rather than a server-side PDF renderer.
- Tribuo ML sales forecasting requires sufficient branch sales history (`min-history-days=45` by default) and does not incorporate external holiday calendars.
- Statistical insights in `InsightsService` are deterministic aggregations and linear trend estimates, not deep learning or generative AI.
- Demo seeding (`SEMS_DEMO_SEED=true`) should be disabled before deploying to a live production environment.

---

## Additional Documentation

- [`DEMO_CREDENTIALS.md`](DEMO_CREDENTIALS.md)
- [`SETUP_AND_DEPLOYMENT.md`](SETUP_AND_DEPLOYMENT.md)
- [`docs/TRIBUO_ML_INTEGRATION.md`](docs/TRIBUO_ML_INTEGRATION.md)
