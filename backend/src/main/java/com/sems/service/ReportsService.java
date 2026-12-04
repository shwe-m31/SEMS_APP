package com.sems.service;

import com.sems.entity.*;
import com.sems.repository.*;
import com.sems.security.AccessControlService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class ReportsService {

    private final AccessControlService accessControl;
    private final SalesRepository salesRepository;
    private final BillRepository billRepository;
    private final ExpenseRepository expenseRepository;
    private final InventoryRepository inventoryRepository;
    private final AttendanceRepository attendanceRepository;
    private final WorkerRepository workerRepository;
    private final TaskRepository taskRepository;
    private final LogisticsRepository logisticsRepository;

    public ReportsService(AccessControlService accessControl,
                          SalesRepository salesRepository,
                          BillRepository billRepository,
                          ExpenseRepository expenseRepository,
                          InventoryRepository inventoryRepository,
                          AttendanceRepository attendanceRepository,
                          WorkerRepository workerRepository,
                          TaskRepository taskRepository,
                          LogisticsRepository logisticsRepository) {
        this.accessControl = accessControl;
        this.salesRepository = salesRepository;
        this.billRepository = billRepository;
        this.expenseRepository = expenseRepository;
        this.inventoryRepository = inventoryRepository;
        this.attendanceRepository = attendanceRepository;
        this.workerRepository = workerRepository;
        this.taskRepository = taskRepository;
        this.logisticsRepository = logisticsRepository;
    }

    public static final List<Map<String, Object>> CATALOG = List.of(
            catalog("daily-sales", "Daily Sales Report"),
            catalog("monthly-sales", "Monthly Sales Report"),
            catalog("revenue", "Revenue Report"),
            catalog("expenses", "Expense Report"),
            catalog("profitability", "Profitability Report"),
            catalog("inventory", "Inventory Report"),
            catalog("low-stock", "Low-Stock Report"),
            catalog("attendance", "Attendance Report"),
            catalog("worker-productivity", "Worker Productivity Report"),
            catalog("task-completion", "Task Completion Report"),
            catalog("logistics", "Logistics Report")
    );

    public Map<String, Object> generate(String type, Long branchId, LocalDate from, LocalDate to) {
        String reportType = type == null ? "daily-sales" : type;
        LocalDate end = to == null ? LocalDate.now() : to;
        LocalDate start = from == null ? end.minusDays(30) : from;
        if (start.isAfter(end)) {
            throw new IllegalArgumentException("The start date must be before the end date");
        }

        List<Branch> branches = accessControl.resolveBranches(branchId);
        List<Long> branchIds = branches.stream().map(Branch::getId).toList();
        Map<Long, String> branchNames = branches.stream()
                .collect(Collectors.toMap(Branch::getId, Branch::getName));

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("type", reportType);
        report.put("from", start.toString());
        report.put("to", end.toString());
        report.put("branchId", branchId);
        report.put("branches", branches.stream().map(b -> Map.of("id", b.getId(), "name", b.getName())).toList());
        report.put("generatedAt", LocalDateTime.now().toString());

        switch (reportType) {
            case "daily-sales" -> dailySales(report, branchIds, start, end);
            case "monthly-sales" -> monthlySales(report, branchIds, start, end);
            case "revenue" -> revenue(report, branchIds, start, end, branchNames);
            case "expenses" -> expenses(report, branchIds, start, end, branchNames);
            case "profitability" -> profitability(report, branchIds, start, end);
            case "inventory" -> inventory(report, branchIds, branchNames, false);
            case "low-stock" -> inventory(report, branchIds, branchNames, true);
            case "attendance" -> attendance(report, branchIds, start, end, branchNames);
            case "worker-productivity" -> workerProductivity(report, branchIds, start, end);
            case "task-completion" -> taskCompletion(report, branchIds, start, end, branchNames);
            case "logistics" -> logistics(report, branchIds, branchNames);
            default -> throw new IllegalArgumentException("Unknown report type: " + reportType);
        }
        report.put("title", CATALOG.stream()
                .filter(c -> c.get("type").equals(reportType))
                .map(c -> c.get("label")).findFirst().orElse(reportType));
        return report;
    }

    private void dailySales(Map<String, Object> report, List<Long> branchIds, LocalDate start, LocalDate end) {
        List<Sales> sales = salesRepository.findByBranchIdInAndSaleDateBetween(branchIds, start, end);
        Map<LocalDate, BigDecimal> revenueByDay = new TreeMap<>();
        Map<LocalDate, BigDecimal> unitsByDay = new TreeMap<>();
        Map<LocalDate, Set<Long>> billsByDay = new TreeMap<>();
        for (Sales sale : sales) {
            if (sale.getSaleDate() == null) continue;
            revenueByDay.merge(sale.getSaleDate(), nz(sale.getAmount()), BigDecimal::add);
            unitsByDay.merge(sale.getSaleDate(), nz(sale.getQuantity()), BigDecimal::add);
            if (sale.getBill() != null) {
                billsByDay.computeIfAbsent(sale.getSaleDate(), k -> new HashSet<>()).add(sale.getBill().getId());
            }
        }
        List<Map<String, Object>> rows = revenueByDay.entrySet().stream()
                .map(e -> row("date", e.getKey().toString(), "revenue", e.getValue(),
                        "units", unitsByDay.getOrDefault(e.getKey(), BigDecimal.ZERO),
                        "bills", billsByDay.getOrDefault(e.getKey(), Set.of()).size()))
                .toList();
        BigDecimal total = revenueByDay.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalRevenue", total);
        summary.put("tradingDays", rows.size());
        summary.put("averageDailyRevenue", rows.isEmpty() ? BigDecimal.ZERO
                : total.divide(BigDecimal.valueOf(rows.size()), 2, RoundingMode.HALF_UP));
        summary.put("bestDay", rows.stream().max(Comparator.comparing(r -> (BigDecimal) r.get("revenue")))
                .map(r -> r.get("date")).orElse("-"));
        apply(report, summary,
                columns(col("date", "Date"), col("revenue", "Revenue (₹)"),
                        col("units", "Units sold"), col("bills", "Bills")), rows);
    }

    private void monthlySales(Map<String, Object> report, List<Long> branchIds, LocalDate start, LocalDate end) {
        List<Sales> sales = salesRepository.findByBranchIdInAndSaleDateBetween(branchIds, start, end);
        Map<YearMonth, BigDecimal> revenue = new TreeMap<>();
        Map<YearMonth, BigDecimal> units = new TreeMap<>();
        for (Sales sale : sales) {
            YearMonth month = YearMonth.from(sale.getSaleDate());
            revenue.merge(month, nz(sale.getAmount()), BigDecimal::add);
            units.merge(month, nz(sale.getQuantity()), BigDecimal::add);
        }
        List<Map<String, Object>> rows = revenue.entrySet().stream()
                .map(e -> row("month", e.getKey().toString(), "revenue", e.getValue(),
                        "units", units.getOrDefault(e.getKey(), BigDecimal.ZERO)))
                .toList();
        BigDecimal total = revenue.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalRevenue", total);
        summary.put("months", rows.size());
        summary.put("averageMonthlyRevenue", rows.isEmpty() ? BigDecimal.ZERO
                : total.divide(BigDecimal.valueOf(rows.size()), 2, RoundingMode.HALF_UP));
        apply(report, summary,
                columns(col("month", "Month"), col("revenue", "Revenue (₹)"), col("units", "Units sold")), rows);
    }

    private void revenue(Map<String, Object> report, List<Long> branchIds, LocalDate start, LocalDate end,
                         Map<Long, String> branchNames) {
        List<Bill> bills = billRepository.findByBranchIdInAndCreatedAtBetween(
                branchIds, start.atStartOfDay(), end.atTime(23, 59, 59));
        List<Map<String, Object>> rows = bills.stream().map(b -> row(
                "billNumber", b.getBillNumber(),
                "date", b.getCreatedAt() != null ? b.getCreatedAt().toLocalDate().toString() : "",
                "branch", b.getBranch() != null ? branchNames.getOrDefault(b.getBranch().getId(), "") : "",
                "customer", b.getCustomerName() != null ? b.getCustomerName() : "Walk-in",
                "subtotal", nz(b.getSubtotal()),
                "discount", nz(b.getDiscount()),
                "tax", nz(b.getTax()),
                "total", nz(b.getTotalAmount()),
                "paymentMethod", b.getPaymentMethod())).toList();

        BigDecimal total = bills.stream().map(b -> nz(b.getTotalAmount())).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal discounts = bills.stream().map(b -> nz(b.getDiscount())).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal tax = bills.stream().map(b -> nz(b.getTax())).reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("bills", bills.size());
        summary.put("grossRevenue", total);
        summary.put("discounts", discounts);
        summary.put("taxCollected", tax);
        summary.put("averageBillValue", bills.isEmpty() ? BigDecimal.ZERO
                : total.divide(BigDecimal.valueOf(bills.size()), 2, RoundingMode.HALF_UP));
        apply(report, summary,
                columns(col("billNumber", "Bill No."), col("date", "Date"), col("branch", "Branch"),
                        col("customer", "Customer"), col("subtotal", "Subtotal (₹)"), col("discount", "Discount (₹)"),
                        col("tax", "Tax (₹)"), col("total", "Total (₹)"), col("paymentMethod", "Payment")), rows);
    }

    private void expenses(Map<String, Object> report, List<Long> branchIds, LocalDate start, LocalDate end,
                          Map<Long, String> branchNames) {
        List<Expense> expenses = expenseRepository.findByBranchIdInAndExpenseDateBetween(branchIds, start, end);
        List<Map<String, Object>> rows = expenses.stream().map(e -> row(
                "date", e.getExpenseDate().toString(),
                "branch", e.getBranch() != null ? branchNames.getOrDefault(e.getBranch().getId(), "") : "",
                "category", e.getCategory().name(),
                "amount", nz(e.getAmount()),
                "description", e.getDescription())).toList();
        BigDecimal total = expenses.stream().map(e -> nz(e.getAmount())).reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<String, BigDecimal> byCategory = new LinkedHashMap<>();
        expenses.forEach(e -> byCategory.merge(e.getCategory().name(), nz(e.getAmount()), BigDecimal::add));
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalExpenses", total);
        summary.put("records", expenses.size());
        summary.put("byCategory", byCategory);
        apply(report, summary,
                columns(col("date", "Date"), col("branch", "Branch"), col("category", "Category"),
                        col("amount", "Amount (₹)"), col("description", "Description")), rows);
    }

    private void profitability(Map<String, Object> report, List<Long> branchIds, LocalDate start, LocalDate end) {
        List<Sales> sales = salesRepository.findByBranchIdInAndSaleDateBetween(branchIds, start, end);
        List<Expense> expenses = expenseRepository.findByBranchIdInAndExpenseDateBetween(branchIds, start, end);

        Map<YearMonth, BigDecimal> revenue = new TreeMap<>();
        Map<YearMonth, BigDecimal> cost = new TreeMap<>();
        sales.forEach(s -> revenue.merge(YearMonth.from(s.getSaleDate()), nz(s.getAmount()), BigDecimal::add));
        expenses.forEach(e -> cost.merge(YearMonth.from(e.getExpenseDate()), nz(e.getAmount()), BigDecimal::add));

        Set<YearMonth> months = new TreeSet<>(revenue.keySet());
        months.addAll(cost.keySet());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (YearMonth month : months) {
            BigDecimal monthRevenue = revenue.getOrDefault(month, BigDecimal.ZERO);
            BigDecimal monthCost = cost.getOrDefault(month, BigDecimal.ZERO);
            BigDecimal profit = monthRevenue.subtract(monthCost);
            rows.add(row("month", month.toString(), "revenue", monthRevenue, "expenses", monthCost,
                    "profit", profit, "marginPercent", monthRevenue.signum() == 0 ? BigDecimal.ZERO
                            : profit.multiply(BigDecimal.valueOf(100)).divide(monthRevenue, 1, RoundingMode.HALF_UP)));
        }
        BigDecimal totalRevenue = revenue.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalCost = cost.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalRevenue", totalRevenue);
        summary.put("totalExpenses", totalCost);
        summary.put("estimatedProfit", totalRevenue.subtract(totalCost));
        summary.put("marginPercent", totalRevenue.signum() == 0 ? BigDecimal.ZERO
                : totalRevenue.subtract(totalCost).multiply(BigDecimal.valueOf(100))
                        .divide(totalRevenue, 1, RoundingMode.HALF_UP));
        apply(report, summary,
                columns(col("month", "Month"), col("revenue", "Revenue (₹)"), col("expenses", "Expenses (₹)"),
                        col("profit", "Estimated Profit (₹)"), col("marginPercent", "Margin %")), rows);
    }

    private void inventory(Map<String, Object> report, List<Long> branchIds, Map<Long, String> branchNames,
                           boolean onlyLowStock) {
        List<Inventory> inventory = inventoryRepository.findByBranchIdIn(branchIds);
        LocalDate today = LocalDate.now();
        List<Map<String, Object>> rows = inventory.stream()
                .filter(i -> !onlyLowStock || (i.getMinimumStockLevel() != null
                        && i.getQuantity().compareTo(i.getMinimumStockLevel()) <= 0))
                .map(i -> row(
                        "name", i.getName(),
                        "branch", i.getBranch() != null ? branchNames.getOrDefault(i.getBranch().getId(), "") : "",
                        "category", i.getCategory() != null ? i.getCategory().name() : "",
                        "quantity", nz(i.getQuantity()),
                        "unit", i.getUnit(),
                        "minimumStockLevel", i.getMinimumStockLevel() != null ? i.getMinimumStockLevel() : BigDecimal.ZERO,
                        "value", nz(i.getQuantity()).multiply(i.getPurchasePrice() != null
                                ? i.getPurchasePrice() : (i.getPrice() != null ? i.getPrice() : BigDecimal.ZERO)),
                        "supplier", i.getSupplier(),
                        "expiryDate", i.getExpiryDate() != null ? i.getExpiryDate().toString() : "",
                        "stockStatus", stockStatus(i)))
                .toList();

        long low = inventory.stream().filter(i -> i.getMinimumStockLevel() != null
                && i.getQuantity().compareTo(i.getMinimumStockLevel()) <= 0).count();
        long critical = inventory.stream().filter(i -> i.getMinimumStockLevel() != null
                && i.getQuantity().compareTo(i.getMinimumStockLevel().multiply(BigDecimal.valueOf(0.5))) <= 0).count();
        long expiring = inventory.stream().filter(i -> i.getExpiryDate() != null
                && !i.getExpiryDate().isAfter(today.plusDays(7))).count();
        BigDecimal value = inventory.stream().map(i -> nz(i.getQuantity()).multiply(
                        i.getPurchasePrice() != null ? i.getPurchasePrice()
                                : (i.getPrice() != null ? i.getPrice() : BigDecimal.ZERO)))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("items", inventory.size());
        summary.put("lowStockItems", low);
        summary.put("criticalItems", critical);
        summary.put("expiringWithin7Days", expiring);
        summary.put("inventoryValue", value);
        apply(report, summary,
                columns(col("name", "Item"), col("branch", "Branch"), col("category", "Category"),
                        col("quantity", "Quantity"), col("unit", "Unit"), col("minimumStockLevel", "Minimum"),
                        col("value", "Stock Value (₹)"), col("supplier", "Supplier"),
                        col("expiryDate", "Expiry"), col("stockStatus", "Status")), rows);
    }

    private void attendance(Map<String, Object> report, List<Long> branchIds, LocalDate start, LocalDate end,
                            Map<Long, String> branchNames) {
        List<Attendance> records = attendanceRepository.findByBranchIdInAndDateBetween(branchIds, start, end);
        List<Map<String, Object>> rows = records.stream().map(a -> {
            long minutes = a.getCheckInTime() != null && a.getCheckOutTime() != null
                    ? Math.max(0, Duration.between(a.getCheckInTime(), a.getCheckOutTime()).toMinutes()) : 0;
            return row(
                    "date", a.getDate().toString(),
                    "worker", a.getWorker() != null && a.getWorker().getUser() != null
                            ? a.getWorker().getUser().getName() : "",
                    "employeeId", a.getWorker() != null ? a.getWorker().getEmployeeId() : "",
                    "branch", a.getBranch() != null ? branchNames.getOrDefault(a.getBranch().getId(), "") : "",
                    "checkIn", a.getCheckInTime() != null ? a.getCheckInTime().toString() : "",
                    "checkOut", a.getCheckOutTime() != null ? a.getCheckOutTime().toString() : "",
                    "hours", BigDecimal.valueOf(minutes).divide(BigDecimal.valueOf(60), 1, RoundingMode.HALF_UP),
                    "status", a.getStatus().name());
        }).toList();

        long present = records.stream().filter(a -> a.getStatus() == Attendance.AttendanceStatus.PRESENT).count();
        long late = records.stream().filter(a -> a.getStatus() == Attendance.AttendanceStatus.LATE).count();
        long absent = records.stream().filter(a -> a.getStatus() == Attendance.AttendanceStatus.ABSENT).count();
        long halfDay = records.stream().filter(a -> a.getStatus() == Attendance.AttendanceStatus.HALF_DAY).count();
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("records", records.size());
        summary.put("present", present);
        summary.put("late", late);
        summary.put("absent", absent);
        summary.put("halfDay", halfDay);
        summary.put("attendanceRate", records.isEmpty() ? BigDecimal.ZERO
                : BigDecimal.valueOf((present + late) * 100.0 / records.size()).setScale(1, RoundingMode.HALF_UP));
        apply(report, summary,
                columns(col("date", "Date"), col("worker", "Worker"), col("employeeId", "Employee ID"),
                        col("branch", "Branch"), col("checkIn", "Check In"), col("checkOut", "Check Out"),
                        col("hours", "Hours"), col("status", "Status")), rows);
    }

    private void workerProductivity(Map<String, Object> report, List<Long> branchIds, LocalDate start, LocalDate end) {
        List<Worker> workers = workerRepository.findByBranchIdIn(branchIds);
        List<Task> tasks = taskRepository.findByBranchIdIn(branchIds);
        List<Attendance> attendance = attendanceRepository.findByBranchIdInAndDateBetween(branchIds, start, end);

        List<Map<String, Object>> rows = new ArrayList<>();
        for (Worker worker : workers) {
            List<Task> workerTasks = tasks.stream()
                    .filter(t -> t.getAssignedTo() != null && t.getAssignedTo().getId().equals(worker.getId()))
                    .toList();
            long completed = workerTasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.COMPLETED).count();
            long overdue = workerTasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.OVERDUE).count();
            long attended = attendance.stream().filter(a -> a.getWorker() != null
                    && a.getWorker().getId().equals(worker.getId())
                    && (a.getStatus() == Attendance.AttendanceStatus.PRESENT
                    || a.getStatus() == Attendance.AttendanceStatus.LATE)).count();
            if (workerTasks.isEmpty() && attended == 0) continue;
            rows.add(row(
                    "worker", worker.getUser() != null ? worker.getUser().getName() : "",
                    "employeeId", worker.getEmployeeId(),
                    "designation", worker.getDesignationLabel(),
                    "assigned", workerTasks.size(),
                    "completed", completed,
                    "overdue", overdue,
                    "completionRate", workerTasks.isEmpty() ? BigDecimal.ZERO
                            : BigDecimal.valueOf(completed * 100.0 / workerTasks.size()).setScale(1, RoundingMode.HALF_UP),
                    "attendanceDays", attended,
                    "note", workerTasks.size() < 3 ? "Small sample" : ""));
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("workers", rows.size());
        summary.put("attendanceRecords", attendance.size());
        summary.put("totalTasks", tasks.size());
        summary.put("completedTasks", tasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.COMPLETED).count());
        apply(report, summary,
                columns(col("worker", "Worker"), col("employeeId", "Employee ID"), col("designation", "Designation"),
                        col("assigned", "Tasks Assigned"), col("completed", "Completed"), col("overdue", "Overdue"),
                        col("completionRate", "Completion %"), col("attendanceDays", "Attendance Days"),
                        col("note", "Note")), rows);
    }

    private void taskCompletion(Map<String, Object> report, List<Long> branchIds, LocalDate start, LocalDate end,
                                Map<Long, String> branchNames) {
        List<Task> tasks = taskRepository.findByBranchIdIn(branchIds).stream()
                .filter(t -> t.getCreatedAt() == null
                        || (!t.getCreatedAt().toLocalDate().isBefore(start) && !t.getCreatedAt().toLocalDate().isAfter(end)))
                .toList();
        List<Map<String, Object>> rows = tasks.stream().map(t -> row(
                "title", t.getTitle(),
                "branch", t.getBranch() != null ? branchNames.getOrDefault(t.getBranch().getId(), "") : "",
                "assignedTo", t.getAssignedTo() != null && t.getAssignedTo().getUser() != null
                        ? t.getAssignedTo().getUser().getName() : "Unassigned",
                "priority", t.getPriority().name(),
                "status", t.getStatus().name(),
                "progress", t.getProgress() != null ? t.getProgress() : 0,
                "dueDate", t.getDueDate() != null ? t.getDueDate().toString() : "",
                "completedAt", t.getCompletedAt() != null ? t.getCompletedAt().toString() : "")).toList();
        long completed = tasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.COMPLETED).count();
        long overdue = tasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.OVERDUE).count();
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("tasks", tasks.size());
        summary.put("completed", completed);
        summary.put("pending", tasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.PENDING).count());
        summary.put("inProgress", tasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.IN_PROGRESS).count());
        summary.put("overdue", overdue);
        summary.put("completionRate", tasks.isEmpty() ? BigDecimal.ZERO
                : BigDecimal.valueOf(completed * 100.0 / tasks.size()).setScale(1, RoundingMode.HALF_UP));
        apply(report, summary,
                columns(col("title", "Task"), col("branch", "Branch"), col("assignedTo", "Assigned To"),
                        col("priority", "Priority"), col("status", "Status"), col("progress", "Progress %"),
                        col("dueDate", "Due Date"), col("completedAt", "Completed At")), rows);
    }

    private void logistics(Map<String, Object> report, List<Long> branchIds, Map<Long, String> branchNames) {
        List<Logistics> shipments = logisticsRepository.findByBranchIdIn(branchIds);
        LocalDate today = LocalDate.now();
        List<Map<String, Object>> rows = shipments.stream().map(l -> row(
                "item", l.getItemName(),
                "branch", l.getBranch() != null ? branchNames.getOrDefault(l.getBranch().getId(), "") : "",
                "source", l.getSource(),
                "destination", l.getDestination(),
                "quantity", nz(l.getQuantity()),
                "unit", l.getUnit(),
                "status", l.getStatus().name(),
                "expectedDate", l.getExpectedDate() != null ? l.getExpectedDate().toString() : "",
                "actualDate", l.getActualDate() != null ? l.getActualDate().toString() : "",
                "delayed", l.getStatus() != Logistics.LogisticsStatus.DELIVERED
                        && l.getExpectedDate() != null && l.getExpectedDate().isBefore(today))).toList();
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("shipments", shipments.size());
        summary.put("delivered", shipments.stream().filter(l -> l.getStatus() == Logistics.LogisticsStatus.DELIVERED).count());
        summary.put("inTransit", shipments.stream().filter(l -> l.getStatus() == Logistics.LogisticsStatus.IN_TRANSIT).count());
        summary.put("pending", shipments.stream().filter(l -> l.getStatus() == Logistics.LogisticsStatus.PENDING).count());
        summary.put("delayed", rows.stream().filter(r -> Boolean.TRUE.equals(r.get("delayed"))).count());
        apply(report, summary,
                columns(col("item", "Item"), col("branch", "Branch"), col("source", "Source"),
                        col("destination", "Destination"), col("quantity", "Quantity"), col("unit", "Unit"),
                        col("status", "Status"), col("expectedDate", "Expected"), col("actualDate", "Delivered"),
                        col("delayed", "Delayed")), rows);
    }

    // --------------------------------------------------------------------- CSV

    @SuppressWarnings("unchecked")
    public String toCsv(Map<String, Object> report) {
        List<Map<String, Object>> columns = (List<Map<String, Object>>) report.get("columns");
        List<Map<String, Object>> rows = (List<Map<String, Object>>) report.get("rows");
        StringBuilder csv = new StringBuilder();
        csv.append("# ").append(report.get("title")).append(" | ")
                .append(report.get("from")).append(" to ").append(report.get("to")).append('\n');
        csv.append(columns.stream().map(c -> escape(String.valueOf(c.get("label"))))
                .collect(Collectors.joining(","))).append('\n');
        for (Map<String, Object> row : rows) {
            csv.append(columns.stream()
                    .map(c -> escape(formatCsv(row.get(String.valueOf(c.get("key"))))))
                    .collect(Collectors.joining(","))).append('\n');
        }
        // Summary block after the detail rows.
        Object summary = report.get("summary");
        if (summary instanceof Map<?, ?> summaryMap && !summaryMap.isEmpty()) {
            csv.append('\n').append(escape("Summary")).append('\n');
            summaryMap.forEach((k, v) -> csv.append(escape(String.valueOf(k))).append(',')
                    .append(escape(formatCsv(v))).append('\n'));
        }
        return csv.toString();
    }

    private String escape(String value) {
        String safe = value == null ? "" : value.replace("\"", "\"\"");
        return "\"" + safe + "\"";
    }

    private String formatCsv(Object value) {
        if (value == null) return "";
        if (value instanceof BigDecimal decimal) return decimal.setScale(2, RoundingMode.HALF_UP).toPlainString();
        return String.valueOf(value);
    }

    private String stockStatus(Inventory item) {
        if (item.getMinimumStockLevel() == null) return "OK";
        if (item.getQuantity().compareTo(item.getMinimumStockLevel().multiply(BigDecimal.valueOf(0.5))) <= 0)
            return "CRITICAL";
        if (item.getQuantity().compareTo(item.getMinimumStockLevel()) <= 0) return "LOW";
        return "OK";
    }

    private void apply(Map<String, Object> report, Map<String, Object> summary,
                       List<Map<String, Object>> columns, List<Map<String, Object>> rows) {
        report.put("summary", summary);
        report.put("columns", columns);
        report.put("rows", rows);
        report.put("rowCount", rows.size());
    }

    private Map<String, Object> col(String key, String label) {
        Map<String, Object> column = new LinkedHashMap<>();
        column.put("key", key);
        column.put("label", label);
        return column;
    }

    @SafeVarargs
    private List<Map<String, Object>> columns(Map<String, Object>... cols) {
        return List.of(cols);
    }

    private static Map<String, Object> catalog(String type, String label) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("type", type);
        entry.put("label", label);
        return entry;
    }

    private BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private Map<String, Object> row(Object... kv) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            map.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return map;
    }
}
