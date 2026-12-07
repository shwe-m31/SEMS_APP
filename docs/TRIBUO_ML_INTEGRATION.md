# Tribuo Machine Learning Integration in SEMS

## 1. Why Tribuo Was Introduced
SEMS previously provided statistical trend forecasting (`InsightsService`) and prototype rule-based predictions (`AiAnalyticsService`). To deliver genuine, data-driven sales forecasting without introducing Python microservices, external AI APIs, or separate ML infrastructure, **Oracle Tribuo 4.3.2** (`org.tribuo:tribuo-regression-tree`) was integrated directly into the existing Spring Boot 3.1.5 / Java 17 backend. Tribuo provides strongly typed Java datasets, Random Forest Regression, and native Protobuf model serialization.

## 2. How SEMS Extracts Historical Sales Data
`SalesFeatureService` queries historical `Sales` records for a specific branch via `SalesRepository.findByBranchId(branchId)` up to yesterday (`LocalDate.now().minusDays(1)`), excluding the incomplete current trading day:
- Line-item amounts (`Sales.amount`) are summed per `saleDate` in a chronological `TreeMap<LocalDate, BigDecimal>`.
- Operational days between the branch's **first recorded sale date** and yesterday that have no transactions are zero-filled (`0.0`), representing genuine zero-sales days without fabricating history before the branch began operating.
- Eligibility is validated against configurable policy properties (`sems.ml.sales-forecast.min-history-days=45`, `warmup-days=30`, `min-non-zero-sales-days=10`, `min-training-samples=10`, `min-validation-samples=5`). If ineligible, training is skipped and an explicit `INSUFFICIENT_DATA` status is returned.

## 3. Features Provided to the Model
Under feature schema `sales-daily-v1`, each target date $t$ is represented using strictly prior observations ($\le t - 1$) to prevent future-data leakage:
- `prev_1d_revenue`: Revenue on $t - 1$
- `prev_7d_avg_revenue`: Mean daily revenue over $[t-7, t-1]$
- `prev_14d_avg_revenue`: Mean daily revenue over $[t-14, t-1]$
- `prev_30d_avg_revenue`: Mean daily revenue over $[t-30, t-1]$
- `same_weekday_last_week_revenue`: Revenue on $t - 7$
- `same_weekday_4w_avg_revenue`: Mean revenue on $t-7, t-14, t-21, t-28$
- `prev_7d_stddev_revenue`: 7-day rolling standard deviation
- `day_of_week` (1–7), `day_of_month` (1–31), `month` (1–12), `is_weekend` (0/1)
- **Target**: `daily_sales_revenue`

## 4. What Random Forest Regression Does in SEMS
`SalesTrainingService` configures Tribuo's `RandomForestTrainer<Regressor>` with `CARTRegressionTrainer` (`MeanSquaredError` impurity, `AveragingCombiner`, default 50 trees, max depth 8, feature subsample 0.7, deterministic seed 42). The ensemble learns non-linear interactions between recent revenue momentum, day-of-week seasonality, and volatility across branches.

## 5. How Training Works
1. Authorized `OWNER` calls `POST /api/ai/ml/train` (or the weekly `SalesTrainingScheduler` runs).
2. A per-branch `AtomicBoolean` lock prevents duplicate concurrent training jobs.
3. `SalesFeatureService` aggregates daily revenue and validates eligibility.
4. Feature rows are split **chronologically** (default 80% train / 20% validation, never random).
5. Tribuo trains the Random Forest on the training split and predicts on the unseen validation split.
6. Metrics are compared against a 7-day moving average baseline on the same validation split.
7. The model is `APPROVED` and promoted only if it outperforms or matches the baseline (`RMSE <= baseline RMSE` and `MAE <= 1.05 * baseline MAE`). Otherwise, it is recorded as `REJECTED` and the previous approved model (or statistical fallback) is retained.

## 6. How Predictions Are Generated (Example Workflow)
Suppose an `OWNER` or `ADMIN` opens **AI Insights** (`GET /api/ai/ml/sales-forecast?branchId=10&horizonDays=7`):
1. `AccessControlService.resolveBranches(10)` verifies the user's organization and branch permissions.
2. `ModelManagementService.loadApprovedModel(orgId, 10)` loads the `APPROVED` `.tribuo` Protobuf model from memory cache or disk.
3. `SalesFeatureService` builds the branch's daily revenue series up to yesterday.
4. For each future day $d = \text{today}+1 \dots \text{today}+7$, `SalesPredictionService` constructs a leak-free `DailyFeatureRow`, runs `model.predict(...)` (clamped at $\ge 0$), and appends the predicted revenue to the rolling series so multi-day autoregressive lag features remain consistent.
5. The API returns the 7 daily predictions, model version, data sufficiency summary, and validation metrics (MAE, RMSE, WAPE, Forecast Bias).

## 7. Model Evaluation
Models are evaluated on unseen chronological validation days using:
- **MAE** (Mean Absolute Error)
- **RMSE** (Root Mean Squared Error)
- **WAPE** (Weighted Absolute Percentage Error, when total actual revenue > 0)
- **Forecast Bias** (mean signed error $\hat{y} - y$)

SEMS compares these against the 7-day moving average baseline and displays actual validation metrics rather than arbitrary confidence percentages.

## 8. Where Model Files Are Stored
Model binaries are never stored in MySQL. `ModelManagementService` serializes approved models using Tribuo's Protobuf API (`model.serializeToFile(path)`) to:
```text
<sems.ml.storage-dir>/sales-forecast/organization-<orgId>/branch-<branchId>/model-v<version>.tribuo
```
Metadata, evaluation metrics, status, and artifact paths are stored in the `ml_model_metadata` table in MySQL.

## 9. How Retraining Works
`SalesTrainingScheduler` runs on a configurable cron (`sems.ml.sales-forecast.cron`, default `0 0 2 * * SUN` — weekly on Sunday at 02:00). It iterates over all branches with per-branch exception isolation and never runs on dashboard page loads.

## 10. Multi-Tenant Data Isolation
- Every controller/service endpoint resolves `organizationId` and `branchId` through `AccessControlService` from the authenticated JWT `UserPrincipal`.
- `OWNER` can view and train branches belonging only to their organization.
- `ADMIN` can view forecasts/metrics only for their assigned branch and cannot trigger training (`@PreAuthorize("hasRole('OWNER')")`).
- `WORKER` is denied access to all `/api/ai/ml/**` endpoints (`403 Forbidden`).
- Models are trained per branch and stored under organization- and branch-scoped directories.

## 11. Troubleshooting Missing or Invalid Models
- **Missing artifact**: If a `.tribuo` file is deleted or moved, `ModelManagementService.loadApprovedModel` logs a warning and returns `MODEL_UNAVAILABLE` without crashing or fabricating predictions; `AiInsights.js` continues displaying the statistical trend.
- **Schema mismatch**: If `featureSchemaVersion` in `ml_model_metadata` does not match `sales-daily-v1`, the old model is rejected safely until retrained.
- **Corrupt file**: Protobuf deserialization errors are caught and logged, returning `MODEL_UNAVAILABLE`. Re-run `POST /api/ai/ml/train` as `OWNER` to generate a fresh artifact.
