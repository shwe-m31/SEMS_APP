package com.sems.service;

import com.sems.entity.*;
import com.sems.repository.*;
import com.sems.security.AccessControlService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Transparent statistical business intelligence.
 *
 * Deliberately NOT machine learning: forecasts use a least-squares linear trend over
 * historical daily revenue, inventory depletion uses average daily consumption, and
 * anomalies are rule based. Every section reports how much data it used so the UI can
 * show "insufficient data" instead of inventing a prediction.
 */
@Service
public class InsightsService {

    private static final String METHOD = "Statistical forecasting (least-squares trend and moving averages) with rule-based anomaly detection";

    private final AccessControlService accessControl;
    private final SalesRepository salesRepository;
    private final BillRepository billRepository;
    private final ExpenseRepository expenseRepository;
    private final InventoryRepository inventoryRepository;
    private final InventoryTransactionRepository transactionRepository;
    private final TaskRepository taskRepository;
    private final AttendanceRepository attendanceRepository;
    private final WorkerRepository workerRepository;
    private final LogisticsRepository logisticsRepository;
    private final BranchRepository branchRepository;

    public InsightsService(AccessControlService accessControl,
                           SalesRepository salesRepository,
                           BillRepository billRepository,
                           ExpenseRepository expenseRepository,
                           InventoryRepository inventoryRepository,
                           InventoryTransactionRepository transactionRepository,
                           TaskRepository taskRepository,
                           AttendanceRepository attendanceRepository,
                           WorkerRepository workerRepository,
                           LogisticsRepository logisticsRepository,
                           BranchRepository branchRepository) {
        this.accessControl = accessControl;
        this.salesRepository = salesRepository;
        this.billRepository = billRepository;
        this.expenseRepository = expenseRepository;
        this.inventoryRepository = inventoryRepository;
        this.transactionRepository = transactionRepository;
        this.taskRepository = taskRepository;
        this.attendanceRepository = attendanceRepository;
        this.workerRepository = workerRepository;
        this.logisticsRepository = logisticsRepository;
        this.branchRepository = branchRepository;
    }

    public Map<String, Object> buildInsights(Long branchId, Integer days) {
        int window = days == null ? 30 : Math.max(7, Math.min(180, days));
        List<Branch> branches = accessControl.resolveBranches(branchId);
        List<Long> branchIds = branches.stream().map(Branch::getId).toList();
        LocalDate to = LocalDate.now();
        LocalDate from = to.minusDays(window - 1L);
        LocalDate previousFrom = from.minusDays(window);
        LocalDate previousTo = from.minusDays(1);

        List<Sales> currentSales = branchIds.isEmpty() ? List.of()
                : salesRepository.findByBranchIdInAndSaleDateBetween(branchIds, from, to);
        List<Sales> previousSales = branchIds.isEmpty() ? List.of()
                : salesRepository.findByBranchIdInAndSaleDateBetween(branchIds, previousFrom, previousTo);
        List<Bill> currentBills = branchIds.isEmpty() ? List.of()
                : billRepository.findByBranchIdInAndCreatedAtBetween(branchIds, from.atStartOfDay(), to.atTime(23, 59, 59));
        List<Expense> currentExpenses = branchIds.isEmpty() ? List.of()
                : expenseRepository.findByBranchIdInAndExpenseDateBetween(branchIds, from, to);
        List<Expense> previousExpenses = branchIds.isEmpty() ? List.of()
                : expenseRepository.findByBranchIdInAndExpenseDateBetween(branchIds, previousFrom, previousTo);
        List<Inventory> inventory = branchIds.isEmpty() ? List.of()
                : inventoryRepository.findByBranchIdIn(branchIds);
        List<Task> tasks = branchIds.isEmpty() ? List.of()
                : taskRepository.findByBranchIdIn(branchIds);
        List<Attendance> attendance = branchIds.isEmpty() ? List.of()
                : attendanceRepository.findByBranchIdInAndDateBetween(branchIds, from, to);
        List<Logistics> logistics = branchIds.isEmpty() ? List.of()
                : logisticsRepository.findByBranchIdIn(branchIds);
        List<Worker> workers = branchIds.isEmpty() ? List.of()
                : workerRepository.findByBranchIdIn(branchIds);
        List<InventoryTransaction> transactions = branchIds.isEmpty() ? List.of()
                : transactionRepository.findByBranchIdInAndCreatedAtBetween(
                        branchIds, LocalDateTime.now().minusDays(30), LocalDateTime.now());

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("generatedAt", LocalDateTime.now().toString());
        root.put("method", METHOD);
        root.put("forecastNotice", "Forecasts are statistical estimates from recorded history, not machine-learning predictions.");
        root.put("scope", scopePayload(branches, branchId, window, from, to));

        Map<String, Object> sales = buildSales(currentSales, previousSales, currentBills, branches, from, to, window);
        Map<String, Object> expenses = buildExpenses(currentExpenses, previousExpenses, branches, from, to);
        Map<String, Object> inventorySection = buildInventory(inventory, transactions, currentSales, to);
        Map<String, Object> workforce = buildWorkforce(tasks, attendance, workers, branches, from, to);
        List<Map<String, Object>> anomalies = detectAnomalies(branches, currentSales, previousSales,
                currentBills, currentExpenses, previousExpenses, inventory, transactions, logistics, to);

        Map<String, Object> summary = buildExecutiveSummary(sales, expenses, inventorySection,
                workforce, anomalies, tasks);
        root.put("executiveSummary", summary);
        root.put("salesIntelligence", sales);
        root.put("inventoryForecasting", inventorySection);
        root.put("workforceAnalytics", workforce);
        root.put("expenseIntelligence", expenses);
        root.put("anomalies", anomalies);
        root.put("recommendedActions", buildRecommendations(summary, sales, inventorySection, expenses, workforce, anomalies));
        root.put("dataQuality", List.of(
                quality("Sales", currentSales.size(), 30, "sales line items in the selected period"),
                quality("Bills", currentBills.size(), 10, "bills in the selected period"),
                quality("Expenses", currentExpenses.size(), 10, "expense records in the selected period"),
                quality("Inventory", inventory.size(), 10, "stock items"),
                quality("Workforce", tasks.size() + attendance.size(), 20, "task and attendance records")
        ));
        return root;
    }

    // ------------------------------------------------------------------ sales

    private Map<String, Object> buildSales(List<Sales> sales, List<Sales> previousSales, List<Bill> bills,
                                           List<Branch> branches, LocalDate from, LocalDate to, int window) {
        BigDecimal revenue = sumSales(sales);
        BigDecimal previousRevenue = sumSales(previousSales);
        BigDecimal growth = percentChange(revenue, previousRevenue);

        Map<LocalDate, BigDecimal> daily = zeroFilledDays(from, to);
        Map<String, BigDecimal> productRevenue = new LinkedHashMap<>();
        Map<String, BigDecimal> productQuantity = new LinkedHashMap<>();
        for (Sales sale : sales) {
            if (sale.getSaleDate() != null && daily.containsKey(sale.getSaleDate())) {
                daily.merge(sale.getSaleDate(), nz(sale.getAmount()), BigDecimal::add);
            }
            String name = sale.getProductName() != null ? sale.getProductName() : "Unnamed item";
            productRevenue.merge(name, nz(sale.getAmount()), BigDecimal::add);
            productQuantity.merge(name, nz(sale.getQuantity()), BigDecimal::add);
        }
        List<Map<String, Object>> trend = daily.entrySet().stream()
                .map(e -> row("date", e.getKey().toString(), "revenue", e.getValue()))
                .toList();

        BigDecimal totalProductRevenue = productRevenue.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        List<Map<String, Object>> topProducts = productRevenue.entrySet().stream()
                .sorted((a, b) -> b.getValue().compareTo(a.getValue()))
                .limit(6)
                .map(e -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("name", e.getKey());
                    item.put("revenue", e.getValue());
                    item.put("quantity", productQuantity.getOrDefault(e.getKey(), BigDecimal.ZERO));
                    item.put("sharePercent", totalProductRevenue.signum() == 0 ? BigDecimal.ZERO
                            : e.getValue().multiply(BigDecimal.valueOf(100))
                                    .divide(totalProductRevenue, 1, RoundingMode.HALF_UP));
                    return item;
                }).toList();

        List<Map<String, Object>> lowPerformers = productRevenue.entrySet().stream()
                .sorted(Map.Entry.comparingByValue())
                .limit(5)
                .map(e -> row("name", e.getKey(), "revenue", e.getValue()))
                .toList();

        Map.Entry<LocalDate, BigDecimal> peak = daily.entrySet().stream()
                .max(Map.Entry.comparingByValue()).orElse(null);

        // Least-squares linear trend on daily revenue, used only when enough history exists.
        List<Map<String, Object>> forecast = new ArrayList<>();
        List<BigDecimal> series = new ArrayList<>(daily.values());
        boolean forecastPossible = series.size() >= 14;
        if (forecastPossible) {
            double[] fit = linearFit(series);
            for (int i = 1; i <= 7; i++) {
                double predicted = fit[0] + fit[1] * (series.size() + i - 1);
                forecast.add(row("date", to.plusDays(i).toString(),
                        "revenue", BigDecimal.valueOf(Math.max(0, predicted)).setScale(0, RoundingMode.HALF_UP),
                        "estimated", true));
            }
        }

        List<Map<String, Object>> branchComparison = new ArrayList<>();
        for (Branch branch : branches) {
            BigDecimal branchRevenue = sales.stream()
                    .filter(s -> s.getBranch() != null && s.getBranch().getId().equals(branch.getId()))
                    .map(s -> nz(s.getAmount())).reduce(BigDecimal.ZERO, BigDecimal::add);
            long branchBills = bills.stream()
                    .filter(b -> b.getBranch() != null && b.getBranch().getId().equals(branch.getId())).count();
            branchComparison.add(row("branchId", branch.getId(), "branchName", branch.getName(),
                    "revenue", branchRevenue, "bills", branchBills));
        }
        branchComparison.sort((a, b) -> ((BigDecimal) b.get("revenue")).compareTo((BigDecimal) a.get("revenue")));

        List<String> insights = new ArrayList<>();
        if (sales.isEmpty()) {
            insights.add("No sales were recorded in this period, so revenue insights are unavailable.");
        } else {
            if (previousRevenue.signum() > 0) {
                String direction = growth.compareTo(BigDecimal.ZERO) >= 0 ? "increased" : "decreased";
                insights.add("Revenue " + direction + " by " + growth.abs().stripTrailingZeros().toPlainString()
                        + "% compared with the previous " + window + " days.");
            } else {
                insights.add("Revenue for this period is ₹" + money(revenue) + "; there is no comparable prior period yet.");
            }
            if (!topProducts.isEmpty()) {
                Map<String, Object> top = topProducts.get(0);
                insights.add(top.get("name") + " is the top seller with ₹" + money((BigDecimal) top.get("revenue"))
                        + " (" + top.get("sharePercent") + "% of product revenue).");
            }
            if (peak != null && peak.getValue().signum() > 0) {
                insights.add("The strongest trading day was " + peak.getKey() + " with ₹" + money(peak.getValue()) + ".");
            }
            BigDecimal averageDaily = revenue.divide(BigDecimal.valueOf(window), 2, RoundingMode.HALF_UP);
            insights.add("Average daily revenue is ₹" + money(averageDaily) + ".");
        }

        Map<String, Object> section = new LinkedHashMap<>();
        section.put("sufficientData", sales.size() >= 10);
        section.put("totalRevenue", revenue);
        section.put("previousPeriodRevenue", previousRevenue);
        section.put("growthPercent", growth);
        section.put("averageDailyRevenue", revenue.divide(BigDecimal.valueOf(window), 2, RoundingMode.HALF_UP));
        section.put("transactions", bills.size());
        section.put("unitsSold", sales.stream().map(s -> nz(s.getQuantity())).reduce(BigDecimal.ZERO, BigDecimal::add));
        section.put("trend", trend);
        section.put("forecast", forecast);
        section.put("forecastAvailable", forecastPossible);
        section.put("topProducts", topProducts);
        section.put("lowPerformers", lowPerformers);
        section.put("branchComparison", branchComparison);
        section.put("confidence", confidence(sales.size(), 60));
        section.put("confidenceBasis", sales.size() + " sales line items; forecasts need at least 14 days of history");
        section.put("insights", insights);
        return section;
    }

    // --------------------------------------------------------------- expenses

    private Map<String, Object> buildExpenses(List<Expense> expenses, List<Expense> previous,
                                              List<Branch> branches, LocalDate from, LocalDate to) {
        BigDecimal total = expenses.stream().map(e -> nz(e.getAmount())).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal previousTotal = previous.stream().map(e -> nz(e.getAmount())).reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, BigDecimal> currentByCategory = new LinkedHashMap<>();
        Map<String, BigDecimal> previousByCategory = new LinkedHashMap<>();
        expenses.forEach(e -> currentByCategory.merge(e.getCategory().name(), nz(e.getAmount()), BigDecimal::add));
        previous.forEach(e -> previousByCategory.merge(e.getCategory().name(), nz(e.getAmount()), BigDecimal::add));

        List<Map<String, Object>> categories = currentByCategory.entrySet().stream()
                .sorted((a, b) -> b.getValue().compareTo(a.getValue()))
                .map(e -> {
                    BigDecimal prior = previousByCategory.getOrDefault(e.getKey(), BigDecimal.ZERO);
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("category", e.getKey());
                    row.put("amount", e.getValue());
                    row.put("sharePercent", total.signum() == 0 ? BigDecimal.ZERO
                            : e.getValue().multiply(BigDecimal.valueOf(100)).divide(total, 1, RoundingMode.HALF_UP));
                    row.put("previousAmount", prior);
                    row.put("changePercent", percentChange(e.getValue(), prior));
                    return row;
                }).toList();

        List<Map<String, Object>> byBranch = new ArrayList<>();
        for (Branch branch : branches) {
            BigDecimal amount = expenses.stream()
                    .filter(e -> e.getBranch() != null && e.getBranch().getId().equals(branch.getId()))
                    .map(e -> nz(e.getAmount())).reduce(BigDecimal.ZERO, BigDecimal::add);
            byBranch.add(row("branchId", branch.getId(), "branchName", branch.getName(), "amount", amount));
        }

        List<String> insights = new ArrayList<>();
        if (expenses.isEmpty()) {
            insights.add("No expenses were recorded in this period.");
        } else {
            insights.add("Total expenses are ₹" + money(total) + ", "
                    + (previousTotal.signum() == 0 ? "with no prior period for comparison."
                    : (total.compareTo(previousTotal) >= 0 ? "up " : "down ")
                    + percentChange(total, previousTotal).abs().stripTrailingZeros().toPlainString() + "% on the previous period."));
            if (!categories.isEmpty()) {
                Map<String, Object> top = categories.get(0);
                insights.add(top.get("category") + " is the largest cost at ₹" + money((BigDecimal) top.get("amount"))
                        + " (" + top.get("sharePercent") + "% of spend).");
            }
            categories.stream()
                    .filter(c -> ((BigDecimal) c.get("changePercent")).compareTo(BigDecimal.valueOf(25)) > 0)
                    .findFirst()
                    .ifPresent(c -> insights.add(c.get("category") + " spending rose "
                            + ((BigDecimal) c.get("changePercent")).stripTrailingZeros().toPlainString()
                            + "% versus the previous period; review recent invoices."));
        }

        Map<String, Object> section = new LinkedHashMap<>();
        section.put("sufficientData", expenses.size() >= 5);
        section.put("total", total);
        section.put("previousPeriodTotal", previousTotal);
        section.put("changePercent", percentChange(total, previousTotal));
        section.put("categories", categories);
        section.put("branchComparison", byBranch);
        section.put("recordCount", expenses.size());
        section.put("insights", insights);
        return section;
    }

    // -------------------------------------------------------------- inventory

    private Map<String, Object> buildInventory(List<Inventory> inventory, List<InventoryTransaction> transactions,
                                               List<Sales> sales, LocalDate today) {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(30);
        Map<Long, BigDecimal> consumedByInventory = new HashMap<>();
        for (InventoryTransaction tx : transactions) {
            if (tx.getCreatedAt() != null && tx.getCreatedAt().isAfter(cutoff)
                    && tx.getTransactionType() == InventoryTransaction.TransactionType.REMOVE
                    && tx.getInventory() != null) {
                consumedByInventory.merge(tx.getInventory().getId(), nz(tx.getQuantity()), BigDecimal::add);
            }
        }

        List<Map<String, Object>> items = new ArrayList<>();
        List<Map<String, Object>> forecastRows = new ArrayList<>();
        int lowStock = 0;
        int critical = 0;
        int expiringSoon = 0;

        for (Inventory item : inventory) {
            BigDecimal consumed = consumedByInventory.getOrDefault(item.getId(), BigDecimal.ZERO);
            if (consumed.signum() == 0) {
                consumed = sales.stream()
                        .filter(s -> s.getBranch() != null && item.getBranch() != null
                                && s.getBranch().getId().equals(item.getBranch().getId())
                                && s.getProductName() != null
                                && s.getProductName().equalsIgnoreCase(item.getName()))
                        .map(s -> nz(s.getQuantity())).reduce(BigDecimal.ZERO, BigDecimal::add);
            }
            BigDecimal avgDaily = consumed.divide(BigDecimal.valueOf(30), 2, RoundingMode.HALF_UP);
            BigDecimal stock = nz(item.getQuantity());
            BigDecimal min = item.getMinimumStockLevel() != null ? item.getMinimumStockLevel() : BigDecimal.TEN;
            Integer daysToDepletion = avgDaily.signum() > 0
                    ? stock.divide(avgDaily, 0, RoundingMode.FLOOR).intValue() : null;
            BigDecimal reorderQty = avgDaily.multiply(BigDecimal.valueOf(7)).add(min).subtract(stock);
            if (reorderQty.compareTo(BigDecimal.ZERO) < 0) reorderQty = BigDecimal.ZERO;

            String risk = "OK";
            if (stock.compareTo(min.multiply(BigDecimal.valueOf(0.5))) <= 0) {
                risk = "CRITICAL";
                critical++;
                lowStock++;
            } else if (stock.compareTo(min) <= 0) {
                risk = "LOW";
                lowStock++;
            } else if (daysToDepletion != null && daysToDepletion <= 3) {
                risk = "DEPLETING";
            }

            boolean expiresSoon = item.getExpiryDate() != null
                    && !item.getExpiryDate().isAfter(today.plusDays(7));
            if (expiresSoon) expiringSoon++;

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("inventoryId", item.getId());
            row.put("name", item.getName());
            row.put("branchId", item.getBranch() != null ? item.getBranch().getId() : null);
            row.put("branchName", item.getBranch() != null ? item.getBranch().getName() : null);
            row.put("category", item.getCategory() != null ? item.getCategory().name() : null);
            row.put("stock", stock);
            row.put("unit", item.getUnit());
            row.put("minimumStockLevel", min);
            row.put("averageDailyUsage", avgDaily);
            row.put("daysToDepletion", daysToDepletion);
            row.put("reorderQuantity", reorderQty.setScale(0, RoundingMode.CEILING));
            row.put("risk", risk);
            row.put("expiryDate", item.getExpiryDate() != null ? item.getExpiryDate().toString() : null);
            row.put("expiresWithin7Days", expiresSoon);
            row.put("purchasePrice", item.getPurchasePrice() != null ? item.getPurchasePrice() : BigDecimal.ZERO);
            row.put("confidence", confidence(30, 30));
            items.add(row);

            if (daysToDepletion != null && daysToDepletion <= 14 && avgDaily.signum() > 0) {
                forecastRows.add(row("name", item.getName(), "unit", item.getUnit(),
                        "currentStock", stock, "averageDailyUsage", avgDaily,
                        "daysToDepletion", daysToDepletion, "projectedStock7Days",
                        stock.subtract(avgDaily.multiply(BigDecimal.valueOf(7))).max(BigDecimal.ZERO),
                        "reorderQuantity", row.get("reorderQuantity"), "risk", risk));
            }
        }
        items.sort(Comparator.comparing(item -> (BigDecimal) item.get("stock")));
        forecastRows.sort(Comparator.comparingInt(a -> (Integer) a.get("daysToDepletion")));

        List<String> insights = new ArrayList<>();
        if (inventory.isEmpty()) {
            insights.add("No inventory items are recorded, so stock forecasting is unavailable.");
        } else {
            insights.add(critical + " item(s) are at critical stock and " + lowStock + " are at or below their minimum level.");
            forecastRows.stream().limit(2).forEach(f -> insights.add(
                    f.get("name") + " may reach its minimum stock in about " + f.get("daysToDepletion")
                            + " day(s) based on the last 30 days of consumption. Suggested reorder: "
                            + f.get("reorderQuantity") + " " + f.get("unit") + "."));
            if (expiringSoon > 0) {
                insights.add(expiringSoon + " item(s) expire within 7 days; prioritise selling or wastage recording.");
            }
        }

        Map<String, Object> section = new LinkedHashMap<>();
        section.put("sufficientData", inventory.size() >= 5);
        section.put("items", items);
        section.put("depletionForecast", forecastRows);
        section.put("lowStockCount", lowStock);
        section.put("criticalCount", critical);
        section.put("expiringWithin7Days", expiringSoon);
        section.put("stockValue", inventory.stream()
                .map(i -> nz(i.getQuantity()).multiply(i.getPurchasePrice() != null
                        ? i.getPurchasePrice() : (i.getPrice() != null ? i.getPrice() : BigDecimal.ZERO)))
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        section.put("confidence", confidence(inventory.size(), 20));
        section.put("confidenceBasis", "Consumption is averaged over the last 30 days of stock movements.");
        section.put("insights", insights);
        return section;
    }

    // -------------------------------------------------------------- workforce

    private Map<String, Object> buildWorkforce(List<Task> tasks, List<Attendance> attendance,
                                               List<Worker> workers, List<Branch> branches,
                                               LocalDate from, LocalDate to) {
        long completed = tasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.COMPLETED).count();
        long overdue = tasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.OVERDUE).count();
        long pending = tasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.PENDING).count();
        long inProgress = tasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.IN_PROGRESS).count();
        BigDecimal completionRate = tasks.isEmpty() ? BigDecimal.ZERO
                : BigDecimal.valueOf(completed * 100.0 / tasks.size()).setScale(1, RoundingMode.HALF_UP);

        long present = attendance.stream()
                .filter(a -> a.getStatus() == Attendance.AttendanceStatus.PRESENT
                        || a.getStatus() == Attendance.AttendanceStatus.LATE).count();
        long late = attendance.stream().filter(a -> a.getStatus() == Attendance.AttendanceStatus.LATE).count();
        long absent = attendance.stream().filter(a -> a.getStatus() == Attendance.AttendanceStatus.ABSENT).count();
        BigDecimal attendanceRate = attendance.isEmpty() ? BigDecimal.ZERO
                : BigDecimal.valueOf(present * 100.0 / attendance.size()).setScale(1, RoundingMode.HALF_UP);

        List<Map<String, Object>> branchComparison = new ArrayList<>();
        for (Branch branch : branches) {
            List<Task> branchTasks = tasks.stream()
                    .filter(t -> t.getBranch() != null && t.getBranch().getId().equals(branch.getId())).toList();
            long branchCompleted = branchTasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.COMPLETED).count();
            List<Attendance> branchAttendance = attendance.stream()
                    .filter(a -> a.getBranch() != null && a.getBranch().getId().equals(branch.getId())).toList();
            long branchPresent = branchAttendance.stream().filter(a -> a.getStatus() == Attendance.AttendanceStatus.PRESENT
                    || a.getStatus() == Attendance.AttendanceStatus.LATE).count();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("branchId", branch.getId());
            row.put("branchName", branch.getName());
            row.put("tasks", branchTasks.size());
            row.put("completionRate", branchTasks.isEmpty() ? BigDecimal.ZERO
                    : BigDecimal.valueOf(branchCompleted * 100.0 / branchTasks.size()).setScale(1, RoundingMode.HALF_UP));
            row.put("attendanceRate", branchAttendance.isEmpty() ? BigDecimal.ZERO
                    : BigDecimal.valueOf(branchPresent * 100.0 / branchAttendance.size()).setScale(1, RoundingMode.HALF_UP));
            row.put("attendanceRecords", branchAttendance.size());
            branchComparison.add(row);
        }

        List<Map<String, Object>> workload = new ArrayList<>();
        for (Worker worker : workers) {
            List<Task> workerTasks = tasks.stream()
                    .filter(t -> t.getAssignedTo() != null && t.getAssignedTo().getId().equals(worker.getId())).toList();
            if (workerTasks.isEmpty()) continue;
            long workerCompleted = workerTasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.COMPLETED).count();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("workerId", worker.getId());
            row.put("name", worker.getUser() != null ? worker.getUser().getName() : "Worker");
            row.put("designation", worker.getDesignationLabel());
            row.put("assigned", workerTasks.size());
            row.put("completed", workerCompleted);
            row.put("completionRate", BigDecimal.valueOf(workerCompleted * 100.0 / workerTasks.size())
                    .setScale(1, RoundingMode.HALF_UP));
            row.put("note", workerTasks.size() < 3 ? "Small sample - not ranked" : "");
            workload.add(row);
        }
        workload.sort((a, b) -> ((Integer) b.get("assigned")).compareTo((Integer) a.get("assigned")));

        List<String> insights = new ArrayList<>();
        if (tasks.isEmpty() && attendance.isEmpty()) {
            insights.add("Not enough task or attendance history in this period to assess productivity.");
        } else {
            insights.add("Task completion rate is " + completionRate + "% across " + tasks.size() + " task(s); "
                    + overdue + " task(s) are overdue.");
            insights.add("Attendance is " + attendanceRate + "% with " + late + " late arrival(s) recorded.");
            if (branchComparison.size() > 1) {
                Map<String, Object> best = branchComparison.stream()
                        .max(Comparator.comparing(b -> (BigDecimal) b.get("completionRate"))).orElse(null);
                Map<String, Object> worst = branchComparison.stream()
                        .min(Comparator.comparing(b -> (BigDecimal) b.get("completionRate"))).orElse(null);
                if (best != null && worst != null && !best.get("branchId").equals(worst.get("branchId"))) {
                    insights.add(best.get("branchName") + " has a higher task completion rate ("
                            + best.get("completionRate") + "%) than " + worst.get("branchName")
                            + " (" + worst.get("completionRate") + "%) this period.");
                }
            }
        }

        Map<String, Object> section = new LinkedHashMap<>();
        section.put("sufficientData", tasks.size() >= 5 || attendance.size() >= 20);
        section.put("totalTasks", tasks.size());
        section.put("completedTasks", completed);
        section.put("pendingTasks", pending);
        section.put("inProgressTasks", inProgress);
        section.put("overdueTasks", overdue);
        section.put("completionRate", completionRate);
        section.put("attendanceRate", attendanceRate);
        section.put("attendanceRecords", attendance.size());
        section.put("lateArrivals", late);
        section.put("absentRecords", absent);
        section.put("headcount", workers.size());
        section.put("branchComparison", branchComparison);
        section.put("workerWorkload", workload);
        section.put("confidence", confidence(tasks.size() * 3 + attendance.size(), 60));
        section.put("confidenceBasis", "Completion rate uses tasks created in this period; worker rows are shown with sample sizes instead of a ranking.");
        section.put("insights", insights);
        return section;
    }

    // --------------------------------------------------------------- anomalies

    private List<Map<String, Object>> detectAnomalies(List<Branch> branches,
                                                     List<Sales> sales, List<Sales> previousSales,
                                                     List<Bill> bills, List<Expense> expenses,
                                                     List<Expense> previousExpenses,
                                                     List<Inventory> inventory,
                                                     List<InventoryTransaction> transactions,
                                                     List<Logistics> logistics,
                                                     LocalDate today) {
        List<Map<String, Object>> anomalies = new ArrayList<>();
        LocalDate yesterday = today.minusDays(1);
        BigDecimal yesterdayRevenue = sales.stream()
                .filter(s -> s.getSaleDate() != null && s.getSaleDate().equals(yesterday))
                .map(s -> nz(s.getAmount())).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal trailingAverage = previousSales.stream().map(s -> nz(s.getAmount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(Math.max(1, previousSales.isEmpty() ? 1 : 30)), 2, RoundingMode.HALF_UP);

        if (trailingAverage.signum() > 0 && yesterdayRevenue.signum() >= 0) {
            BigDecimal drop = trailingAverage.subtract(yesterdayRevenue)
                    .multiply(BigDecimal.valueOf(100)).divide(trailingAverage, 1, RoundingMode.HALF_UP);
            if (drop.compareTo(BigDecimal.valueOf(40)) > 0) {
                anomalies.add(anomaly("SALES", "HIGH",
                        "Sales on " + yesterday + " were ₹" + money(yesterdayRevenue) + ", "
                                + drop.stripTrailingZeros().toPlainString()
                                + "% below the recent daily average of ₹" + money(trailingAverage) + ".",
                        null, Map.of("revenue", yesterdayRevenue, "averageDaily", trailingAverage),
                        "Check for stock-outs, staff shortages or a missed billing day."));
            }
        }

        for (Bill bill : bills) {
            if (bill.getSubtotal() == null || bill.getSubtotal().signum() == 0 || bill.getDiscount() == null) continue;
            BigDecimal ratio = bill.getDiscount().multiply(BigDecimal.valueOf(100))
                    .divide(bill.getSubtotal(), 1, RoundingMode.HALF_UP);
            if (ratio.compareTo(BigDecimal.valueOf(20)) > 0) {
                anomalies.add(anomaly("BILLING", ratio.compareTo(BigDecimal.valueOf(40)) > 0 ? "HIGH" : "MEDIUM",
                        "Bill " + bill.getBillNumber() + " carries a " + ratio + "% discount (₹"
                                + money(bill.getDiscount()) + " on ₹" + money(bill.getSubtotal()) + ").",
                        bill.getBranch() != null ? bill.getBranch().getId() : null,
                        Map.of("billId", bill.getId(), "discountPercent", ratio),
                        "Confirm the discount was authorised and the reason is recorded."));
            }
        }

        for (Inventory item : inventory) {
            BigDecimal min = item.getMinimumStockLevel() != null ? item.getMinimumStockLevel() : BigDecimal.TEN;
            if (nz(item.getQuantity()).compareTo(min.multiply(BigDecimal.valueOf(0.5))) <= 0) {
                anomalies.add(anomaly("INVENTORY", "CRITICAL",
                        item.getName() + " stock (" + item.getQuantity() + " " + item.getUnit()
                                + ") is below half of its minimum level (" + min + ").",
                        item.getBranch() != null ? item.getBranch().getId() : null,
                        Map.of("inventoryId", item.getId(), "quantity", item.getQuantity(), "minimum", min),
                        "Raise a purchase order and verify recent consumption entries."));
            }
        }

        Map<String, BigDecimal> currentExpenseByCategory = new HashMap<>();
        Map<String, BigDecimal> previousExpenseByCategory = new HashMap<>();
        expenses.forEach(e -> currentExpenseByCategory.merge(e.getCategory().name(), nz(e.getAmount()), BigDecimal::add));
        previousExpenses.forEach(e -> previousExpenseByCategory.merge(e.getCategory().name(), nz(e.getAmount()), BigDecimal::add));
        currentExpenseByCategory.forEach((category, amount) -> {
            BigDecimal prior = previousExpenseByCategory.getOrDefault(category, BigDecimal.ZERO);
            if (prior.signum() > 0 && amount.compareTo(prior.multiply(BigDecimal.valueOf(1.5))) > 0) {
                anomalies.add(anomaly("EXPENSE", "MEDIUM",
                        category + " spending rose from ₹" + money(prior) + " to ₹" + money(amount)
                                + " versus the previous period.",
                        null, Map.of("category", category, "current", amount, "previous", prior),
                        "Review the underlying invoices before approving further spend."));
            }
        });

        for (Logistics shipment : logistics) {
            if (shipment.getStatus() != Logistics.LogisticsStatus.DELIVERED
                    && shipment.getExpectedDate() != null
                    && shipment.getExpectedDate().isBefore(today)) {
                anomalies.add(anomaly("LOGISTICS", "HIGH",
                        "Delivery of " + shipment.getItemName() + " to " + shipment.getDestination()
                                + " was expected on " + shipment.getExpectedDate() + " but is still "
                                + shipment.getStatus() + ".",
                        shipment.getBranch() != null ? shipment.getBranch().getId() : null,
                        Map.of("logisticsId", shipment.getId(), "expectedDate", shipment.getExpectedDate().toString()),
                        "Contact the supplier/transporter and update the delivery status."));
            }
        }

        Map<Long, Integer> adjustmentsByItem = new HashMap<>();
        for (InventoryTransaction tx : transactions) {
            if (tx.getInventory() != null && tx.getTransactionType() == InventoryTransaction.TransactionType.UPDATE) {
                adjustmentsByItem.merge(tx.getInventory().getId(), 1, Integer::sum);
            }
        }
        adjustmentsByItem.forEach((inventoryId, count) -> {
            if (count >= 3) {
                inventory.stream().filter(i -> i.getId().equals(inventoryId)).findFirst()
                        .ifPresent(item -> anomalies.add(anomaly("STOCK_UPDATE", "MEDIUM",
                                item.getName() + " has " + count + " manual stock adjustments in the last 30 days.",
                                item.getBranch() != null ? item.getBranch().getId() : null,
                                Map.of("inventoryId", inventoryId, "adjustments", count),
                                "Investigate whether deliveries are being booked as adjustments.")));
            }
        });

        Map<Long, String> branchNames = branches.stream()
                .collect(Collectors.toMap(Branch::getId, Branch::getName));
        anomalies.forEach(a -> {
            Object id = a.get("branchId");
            if (id instanceof Long branchId) {
                a.put("branchName", branchNames.getOrDefault(branchId, "Branch"));
            } else {
                a.put("branchName", branches.size() == 1 ? branches.get(0).getName() : "All branches");
            }
        });
        return anomalies;
    }

    private Map<String, Object> anomaly(String type, String severity, String description, Long branchId,
                                        Map<String, Object> supportingData, String action) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("type", type);
        row.put("severity", severity);
        row.put("description", description);
        row.put("branchId", branchId);
        row.put("detectedAt", LocalDate.now().toString());
        row.put("supportingData", supportingData);
        row.put("recommendedAction", action);
        row.put("reviewStatus", "OPEN");
        return row;
    }

    // ------------------------------------------------------------- summary/recs

    private Map<String, Object> buildExecutiveSummary(Map<String, Object> sales, Map<String, Object> expenses,
                                                      Map<String, Object> inventory, Map<String, Object> workforce,
                                                      List<Map<String, Object>> anomalies, List<Task> tasks) {
        BigDecimal revenue = (BigDecimal) sales.get("totalRevenue");
        BigDecimal expenseTotal = (BigDecimal) expenses.get("total");
        BigDecimal profit = revenue.subtract(expenseTotal);
        BigDecimal margin = revenue.signum() == 0 ? BigDecimal.ZERO
                : profit.multiply(BigDecimal.valueOf(100)).divide(revenue, 1, RoundingMode.HALF_UP);

        long criticalAnomalies = anomalies.stream()
                .filter(a -> "CRITICAL".equals(a.get("severity")) || "HIGH".equals(a.get("severity"))).count();

        String headline;
        if ((Boolean) sales.get("sufficientData")) {
            headline = "Revenue is ₹" + money(revenue) + " with an estimated gross profit of ₹" + money(profit)
                    + ". " + criticalAnomalies + " high-priority operational signal(s) need attention.";
        } else if (revenue.signum() > 0) {
            headline = "Limited sales history (₹" + money(revenue) + "). Treat trends as indicative until more data is recorded.";
        } else {
            headline = "No sales history is recorded for this period. Record billing to unlock business insights.";
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("headline", headline);
        summary.put("revenue", revenue);
        summary.put("expenses", expenseTotal);
        summary.put("estimatedGrossProfit", profit);
        summary.put("marginPercent", margin);
        summary.put("growthPercent", sales.get("growthPercent"));
        summary.put("lowStockCount", inventory.get("lowStockCount"));
        summary.put("criticalStockCount", inventory.get("criticalCount"));
        summary.put("overdueTasks", workforce.get("overdueTasks"));
        summary.put("completionRate", workforce.get("completionRate"));
        summary.put("anomalyCount", anomalies.size());
        summary.put("highPriorityAnomalies", criticalAnomalies);
        summary.put("pendingTasks", tasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.PENDING).count());
        return summary;
    }

    private List<Map<String, Object>> buildRecommendations(Map<String, Object> summary, Map<String, Object> sales,
                                                           Map<String, Object> inventory, Map<String, Object> expenses,
                                                           Map<String, Object> workforce,
                                                           List<Map<String, Object>> anomalies) {
        List<Map<String, Object>> actions = new ArrayList<>();
        int criticalStock = (Integer) inventory.get("criticalCount");
        if (criticalStock > 0) {
            actions.add(action("Replenish critical stock",
                    "Raise purchase orders for the " + criticalStock + " item(s) at critical level before the next trading day.",
                    "HIGH", "Inventory"));
        }
        long overdue = (Long) workforce.get("overdueTasks");
        if (overdue > 0) {
            actions.add(action("Clear overdue tasks",
                    overdue + " task(s) are overdue. Reassign or reschedule them and record the reason.",
                    "HIGH", "Workforce"));
        }
        if (anomalies.stream().anyMatch(a -> "SALES".equals(a.get("type")))) {
            actions.add(action("Investigate the sales dip",
                    "Compare yesterday's bills, stock-outs and staff attendance to find the cause of the drop.",
                    "HIGH", "Sales"));
        }
        if (anomalies.stream().anyMatch(a -> "BILLING".equals(a.get("type")))) {
            actions.add(action("Review discounts",
                    "Several bills carry unusually high discounts. Confirm authorisation and tighten discount approval.",
                    "MEDIUM", "Billing"));
        }
        BigDecimal growth = (BigDecimal) sales.get("growthPercent");
        if (growth != null && growth.compareTo(BigDecimal.ZERO) > 0) {
            actions.add(action("Protect the momentum",
                    "Revenue is growing. Keep best-selling items in stock and schedule staff for peak days.",
                    "MEDIUM", "Sales"));
        }
        if (((BigDecimal) summary.get("marginPercent")).compareTo(BigDecimal.valueOf(10)) < 0
                && ((BigDecimal) summary.get("revenue")).signum() > 0) {
            actions.add(action("Improve margin",
                    "Estimated margin is under 10%. Review the largest expense categories and product pricing.",
                    "MEDIUM", "Finance"));
        }
        if (((Boolean) inventory.get("sufficientData"))) {
            actions.add(action("Use the replenishment list",
                    "The inventory forecast lists reorder quantities based on the last 30 days of consumption.",
                    "LOW", "Inventory"));
        }
        if (actions.isEmpty()) {
            actions.add(action("Keep recording operations",
                    "Add more sales, expenses and inventory movements so the statistical models can produce richer guidance.",
                    "LOW", "Data"));
        }
        return actions;
    }

    private Map<String, Object> action(String title, String detail, String priority, String area) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("title", title);
        row.put("action", detail);
        row.put("priority", priority);
        row.put("area", area);
        return row;
    }

    // ------------------------------------------------------------------ helpers

    private Map<String, Object> scopePayload(List<Branch> branches, Long requestedBranchId,
                                             int days, LocalDate from, LocalDate to) {
        List<Map<String, Object>> branchPayload = branches.stream()
                .map(b -> row("id", b.getId(), "name", b.getName(), "code", b.getBranchCode()))
                .toList();
        AccessControlService.Actor actor = accessControl.current();
        Map<String, Object> scope = new LinkedHashMap<>();
        scope.put("branchId", requestedBranchId);
        scope.put("branches", branchPayload);
        scope.put("days", days);
        scope.put("from", from.toString());
        scope.put("to", to.toString());
        scope.put("organizationId", actor.organizationId());
        scope.put("organizationName", actor.organization() != null ? actor.organization().getName() : null);
        return scope;
    }

    private Map<String, Object> quality(String area, int records, int required, String description) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("area", area);
        row.put("records", records);
        row.put("required", required);
        row.put("status", records >= required ? "SUFFICIENT" : (records == 0 ? "NO_DATA" : "LIMITED"));
        row.put("description", description);
        return row;
    }

    private BigDecimal confidence(int samples, int target) {
        if (samples <= 0) return BigDecimal.ZERO;
        BigDecimal ratio = BigDecimal.valueOf(Math.min(1.0, (double) samples / Math.max(1, target)));
        return BigDecimal.valueOf(40 + ratio.doubleValue() * 50).setScale(0, RoundingMode.HALF_UP);
    }

    private Map<LocalDate, BigDecimal> zeroFilledDays(LocalDate from, LocalDate to) {
        Map<LocalDate, BigDecimal> days = new LinkedHashMap<>();
        long total = ChronoUnit.DAYS.between(from, to);
        for (long i = 0; i <= total; i++) {
            days.put(from.plusDays(i), BigDecimal.ZERO);
        }
        return days;
    }

    private double[] linearFit(List<BigDecimal> values) {
        int n = values.size();
        double sumX = 0, sumY = 0, sumXY = 0, sumX2 = 0;
        for (int i = 0; i < n; i++) {
            double y = values.get(i).doubleValue();
            sumX += i;
            sumY += y;
            sumXY += i * y;
            sumX2 += (double) i * i;
        }
        double denominator = n * sumX2 - sumX * sumX;
        double slope = denominator == 0 ? 0 : (n * sumXY - sumX * sumY) / denominator;
        double intercept = (sumY - slope * sumX) / n;
        return new double[]{intercept, slope};
    }

    private BigDecimal sumSales(List<Sales> sales) {
        return sales.stream().map(s -> nz(s.getAmount())).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private BigDecimal percentChange(BigDecimal current, BigDecimal previous) {
        if (previous == null || previous.signum() == 0) {
            return current != null && current.signum() > 0 ? BigDecimal.valueOf(100) : BigDecimal.ZERO;
        }
        return current.subtract(previous).multiply(BigDecimal.valueOf(100))
                .divide(previous, 1, RoundingMode.HALF_UP);
    }

    private String money(BigDecimal value) {
        return value == null ? "0" : value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private Map<String, Object> row(Object... kv) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            map.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return map;
    }
}
