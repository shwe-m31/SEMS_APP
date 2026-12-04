# SEMS Setup and Deployment Guide

This guide covers local setup, demo seeding, verification of the interconnected workflows, and a deployment checklist.

## 1. Requirements

| Component | Version |
|---|---|
| Java | 17+ |
| Maven | 3.6+ |
| Node.js | 18+ |
| MySQL | 8+ |

## 2. Database

Create the database and apply the scripts in order:

```bash
mysql -u root -p -e "CREATE DATABASE IF NOT EXISTS sems_db CHARACTER SET utf8mb4;"
mysql -u root -p sems_db < database/sems_schema.sql
mysql -u root -p sems_db < database/migration_v2.sql
mysql -u root -p sems_db < database/migration_v3_multitenant.sql
```

For development you may skip the scripts: `spring.jpa.hibernate.ddl-auto=update` creates missing tables/columns
without deleting existing data. Migrations are for controlled/production schema changes.

**Never** drop or recreate a database that contains real data. The demo seeder is additive.

## 3. Environment variables

Set these in your shell, IDE run configuration, or hosting provider:

```bash
export DATABASE_URL="jdbc:mysql://localhost:3306/sems_db?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
export DATABASE_USERNAME="root"
export DATABASE_PASSWORD="your-password"
export JWT_SECRET="a-random-secret-at-least-64-bytes-long-for-HS512-signing"
export CORS_ALLOWED_ORIGINS="http://localhost:3000"
export SEMS_DEMO_SEED="true"     # false in production
```

Frontend (optional):

```bash
export REACT_APP_API_URL="http://localhost:8080/api"
```

## 4. Run locally

Backend:

```bash
cd backend
mvn spring-boot:run
```

Frontend (second terminal):

```bash
cd frontend
npm install
npm start
```

Open `http://localhost:3000` and sign in with any account from `DEMO_CREDENTIALS.md` (`Demo@123`).

## 5. What happens on first backend start

`DemoDataSeeder` runs once per organization and:

1. Reuses an organization with the exact business name, or creates it with an owner.
2. Creates two branches (`Main Branch`, `City Branch`) when none exist.
3. Creates 1 admin per branch and 3 workers per branch, with unique emails and employee IDs.
4. Creates suppliers, products, raw materials, inventory (min/max/expiry/batch/supplier), recipes.
5. Generates ~90 days of deterministic (`Random(4200+index)`) bills, bill items, sales, expenses, tasks,
   attendance, worker shifts and logistics.
6. Scales sale line amounts so `SUM(sales.amount)` equals the bill total, and derives stock so the ledger reconciles.
7. Skips a branch entirely if it already has bills — existing history is never overwritten.

Disable with `SEMS_DEMO_SEED=false`.

## 6. Verifying the workflows

Use the UI or the API (`Authorization: Bearer <token>`):

| Scenario | Steps |
|---|---|
| Owner overview | Login `owner@helloworldbakery.in`; check revenue, expenses, profit, branches, inventory, AI Insights. |
| Admin creates task | Login `manager1@helloworldbakery.in`; Tasks → Create; assign a Main Branch worker. |
| Worker receives task | Login as that worker; task appears without refresh (WebSocket) or after Refresh (polling fallback). |
| Worker completes task | Start → Progress → Complete with notes; admin dashboard/notifications update. |
| Billing | Admin → Billing; sell 20 Chocolate Cakes; verify bill, items, sales, stock deduction, transaction ledger, low-stock alert. |
| Owner sees updates | Owner dashboard reflects the sale and inventory movement. |
| Restaurant data | Login `owner@spicegarden.in`; menu/ingredient products, tasks, sales are restaurant-specific. |
| Tenant isolation | With a bakery token, request `/api/branches/{id}` for a Spice Garden branch → 403; worker requesting another worker's attendance → 403. |
| AI Insights | Insights page shows figures computed from the period's records, with insufficient-data messages where applicable. |
| Reports | Reports match DB totals for the selected date/branch; CSV opens with ₹ intact. |
| Real-time | Two browsers (admin + worker); task assignment and completion propagate without manual refresh. |

Useful SQL checks:

```sql
SELECT b.bill_number, b.total_amount, SUM(s.amount) AS sales_total
FROM bills b JOIN sales s ON s.bill_number = b.bill_number
GROUP BY b.id HAVING ABS(b.total_amount - SUM(s.amount)) > 0.01;

SELECT i.name, i.quantity, i.minimum_stock_level
FROM inventory i WHERE i.quantity <= i.minimum_stock_level;

SELECT status, COUNT(*) FROM tasks GROUP BY status;
```

## 7. Automated tests

```bash
cd backend
mvn test
```

Includes `AccessControlServiceTest` (admin branch pinning, owner cross-organization denial, worker record isolation)
and `RestaurantWorkflowIntegrationTest` (full order → payment → inventory → issue workflow).

## 8. Production deployment checklist

1. `SEMS_DEMO_SEED=false` — never ship demo credentials.
2. Strong `DATABASE_PASSWORD` and a unique `JWT_SECRET` (64+ bytes); no defaults in the environment.
3. Restrict `CORS_ALLOWED_ORIGINS` to the real SPA origin.
4. Run the SQL migrations explicitly and take a backup before deploying.
5. Build frontend: `cd frontend && npm run build`; serve `frontend/build` from a static host or reverse proxy.
6. Build backend: `cd backend && mvn clean package`; run `java -jar target/*.jar` behind HTTPS.
7. Proxy `/api` and `/ws` to the backend; WebSocket requires `Upgrade`/`Connection` headers and a token query parameter.
8. Set `spring.jpa.hibernate.ddl-auto=validate` (or `none`) once the schema is managed by migrations.
9. Monitor the `inventory_transactions`, `task_status_history` and `notifications` tables for workflow health.
10. Replace demo data with real onboarding before handing the system to a customer.

## 9. Troubleshooting

- **`Access denied` after login** — the account has `mustChangePassword=true`; change the password first.
- **WebSocket not connecting** — verify the token query parameter, reverse-proxy upgrade headers, and that the
  frontend API base points at the same host/port as `/ws`.
- **Empty dashboards** — no records in the selected date range; widen the filter or confirm seeding ran.
- **Seeder skipped a business** — that organization already has bills; existing history is intentionally preserved.
