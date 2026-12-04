package com.sems.service;

import com.sems.entity.*;
import com.sems.repository.*;
import com.sems.security.AccessControlService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class DashboardService {

    private final BranchRepository branchRepository;
    private final WorkerRepository workerRepository;
    private final TaskRepository taskRepository;
    private final AttendanceRepository attendanceRepository;
    private final InventoryRepository inventoryRepository;
    private final SalesRepository salesRepository;
    private final ExpenseRepository expenseRepository;
    private final UserRepository userRepository;
    private final AdminRepository adminRepository;
    private final RestaurantOrderRepository orderRepository;
    private final BillRepository billRepository;
    private final WorkerShiftRepository workerShiftRepository;
    private final LogisticsRepository logisticsRepository;
    private final SupplierRepository supplierRepository;
    private final NotificationRepository notificationRepository;
    private final WorkerIssueRepository workerIssueRepository;
    private final TaskService taskService;
    private final AccessControlService accessControl;

    public DashboardService(BranchRepository branchRepository, WorkerRepository workerRepository,
                            TaskRepository taskRepository, AttendanceRepository attendanceRepository,
                            InventoryRepository inventoryRepository, SalesRepository salesRepository,
                            ExpenseRepository expenseRepository, UserRepository userRepository,
                            AdminRepository adminRepository, RestaurantOrderRepository orderRepository,
                            BillRepository billRepository, WorkerShiftRepository workerShiftRepository,
                            LogisticsRepository logisticsRepository, SupplierRepository supplierRepository,
                            NotificationRepository notificationRepository,
                            WorkerIssueRepository workerIssueRepository,
                            TaskService taskService,
                            AccessControlService accessControl) {
        this.branchRepository = branchRepository;
        this.workerRepository = workerRepository;
        this.taskRepository = taskRepository;
        this.attendanceRepository = attendanceRepository;
        this.inventoryRepository = inventoryRepository;
        this.salesRepository = salesRepository;
        this.expenseRepository = expenseRepository;
        this.userRepository = userRepository;
        this.adminRepository = adminRepository;
        this.orderRepository = orderRepository;
        this.billRepository = billRepository;
        this.workerShiftRepository = workerShiftRepository;
        this.logisticsRepository = logisticsRepository;
        this.supplierRepository = supplierRepository;
        this.notificationRepository = notificationRepository;
        this.workerIssueRepository = workerIssueRepository;
        this.taskService = taskService;
        this.accessControl = accessControl;
    }

    private void checkPasswordChangeRequired(Long userId) {
        User user = userRepository.findById(userId).orElse(null);
        if (user != null && Boolean.TRUE.equals(user.getMustChangePassword())) {
            throw new AccessDeniedException("Password change required before accessing system resources");
        }
    }

    public Map<String, Object> getOwnerDashboard() {
        return getOwnerDashboard(null, null, null);
    }

    public Map<String, Object> getOwnerDashboard(Long requestedBranchId, LocalDate from, LocalDate to) {
        checkPasswordChangeRequired(accessControl.currentUserId());
        AccessControlService.Actor actor = accessControl.current();
        Organization organization = actor.organization();
        if (organization == null) return null;

        LocalDate end = to != null ? to : LocalDate.now();
        LocalDate start = from != null ? from : end.minusDays(29);
        if (start.isAfter(end)) {
            throw new IllegalArgumentException("The start date must be before the end date");
        }
        List<Branch> branches = accessControl.resolveBranches(requestedBranchId);
        List<Long> branchIds = branches.stream().map(Branch::getId).toList();
        // Keep overdue status current so dashboards never disagree with task lists.
        taskService.markOverdueTasksForBranches(branchIds);

        List<Sales> sales = branchIds.isEmpty() ? List.of()
                : salesRepository.findByBranchIdInAndSaleDateBetween(branchIds, start, end);
        List<Sales> todaySales = branchIds.isEmpty() ? List.of()
                : salesRepository.findByBranchIdInAndSaleDateBetween(branchIds, LocalDate.now(), LocalDate.now());
        List<Expense> expenses = branchIds.isEmpty() ? List.of()
                : expenseRepository.findByBranchIdInAndExpenseDateBetween(branchIds, start, end);
        List<Expense> todayExpenses = branchIds.isEmpty() ? List.of()
                : expenseRepository.findByBranchIdInAndExpenseDateBetween(branchIds, LocalDate.now(), LocalDate.now());
        List<Inventory> inventory = branchIds.isEmpty() ? List.of()
                : inventoryRepository.findByBranchIdIn(branchIds);
        List<Task> tasks = branchIds.isEmpty() ? List.of() : taskRepository.findByBranchIdIn(branchIds);
        List<Attendance> todayAttendance = branchIds.isEmpty() ? List.of()
                : attendanceRepository.findByBranchIdInAndDateBetween(branchIds, LocalDate.now(), LocalDate.now());
        List<Bill> bills = branchIds.isEmpty() ? List.of()
                : billRepository.findByBranchIdInAndCreatedAtBetween(branchIds,
                        start.atStartOfDay(), end.atTime(23, 59, 59));
        List<Logistics> shipments = branchIds.isEmpty() ? List.of() : logisticsRepository.findByBranchIdIn(branchIds);
        List<Worker> workers = branchIds.isEmpty() ? List.of() : workerRepository.findByBranchIdIn(branchIds);

        BigDecimal totalRevenue = sumSales(sales);
        BigDecimal totalExpenses = expenses.stream().map(e -> nz(e.getAmount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal todayRevenue = sumSales(todaySales);
        BigDecimal todayExpenseTotal = todayExpenses.stream().map(e -> nz(e.getAmount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<Map<String, Object>> branchDetails = new ArrayList<>();
        List<Map<String, Object>> branchPerformance = new ArrayList<>();
        List<Map<String, Object>> admins = new ArrayList<>();
        for (Branch branch : branches) {
            List<Worker> branchWorkers = workerRepository.findByBranchId(branch.getId());
            List<Admin> branchAdmins = adminRepository.findByBranchId(branch.getId());
            List<Inventory> branchInventory = inventoryRepository.findByBranchId(branch.getId());
            List<Sales> branchTodaySales = todaySales.stream()
                    .filter(s -> s.getBranch() != null && s.getBranch().getId().equals(branch.getId())).toList();
            BigDecimal branchTodayRevenue = sumSales(branchTodaySales);
            long branchTodayBills = bills.stream().filter(b -> b.getBranch() != null
                    && b.getBranch().getId().equals(branch.getId())
                    && b.getCreatedAt() != null && b.getCreatedAt().toLocalDate().isEqual(LocalDate.now())).count();
            long branchLowStock = branchInventory.stream().filter(this::isLowStock).count();
            long branchCritical = branchInventory.stream().filter(this::isCriticalStock).count();
            long branchPresent = todayAttendance.stream()
                    .filter(a -> a.getBranch() != null && a.getBranch().getId().equals(branch.getId())
                            && (a.getStatus() == Attendance.AttendanceStatus.PRESENT
                            || a.getStatus() == Attendance.AttendanceStatus.LATE)).count();

            for (Admin admin : branchAdmins) {
                Map<String, Object> adminMap = new LinkedHashMap<>();
                adminMap.put("id", admin.getId());
                adminMap.put("name", admin.getUser().getName());
                adminMap.put("email", admin.getUser().getEmail());
                adminMap.put("phone", admin.getUser().getPhone());
                adminMap.put("username", admin.getUser().getUsername());
                adminMap.put("designation", admin.getDesignation());
                adminMap.put("branchId", branch.getId());
                adminMap.put("branchName", branch.getName());
                adminMap.put("branchCode", branch.getBranchCode());
                adminMap.put("mustChangePassword", admin.getUser().getMustChangePassword());
                admins.add(adminMap);
            }

            Map<String, Object> branchMap = new LinkedHashMap<>();
            branchMap.put("id", branch.getId());
            branchMap.put("name", branch.getName());
            branchMap.put("branchCode", branch.getBranchCode());
            branchMap.put("state", branch.getState());
            branchMap.put("city", branch.getCity());
            branchMap.put("pincode", branch.getPincode());
            branchMap.put("category", branch.getCategory() != null ? branch.getCategory() : organization.getCategory());
            branchMap.put("organizationType", branch.getOrganizationType() != null
                    ? branch.getOrganizationType() : organization.getSubCategory());
            branchMap.put("location", branch.getLocation());
            branchMap.put("address", branch.getAddress());
            branchMap.put("phone", branch.getPhone());
            branchMap.put("workerCount", branchWorkers.size());
            branchMap.put("todaySales", branchTodayRevenue);
            branchMap.put("todayBills", branchTodayBills);
            branchMap.put("unitsSoldToday", branchTodaySales.stream().map(Sales::getQuantity)
                    .reduce(BigDecimal.ZERO, BigDecimal::add));
            branchMap.put("lowStockCount", branchLowStock);
            branchMap.put("criticalStockCount", branchCritical);
            branchMap.put("presentCount", branchPresent);
            branchMap.put("admin", branchAdmins.isEmpty() ? null : Map.of(
                    "id", branchAdmins.get(0).getId(),
                    "name", branchAdmins.get(0).getUser().getName(),
                    "email", branchAdmins.get(0).getUser().getEmail(),
                    "username", branchAdmins.get(0).getUser().getUsername() != null
                            ? branchAdmins.get(0).getUser().getUsername() : "",
                    "designation", branchAdmins.get(0).getDesignation() != null
                            ? branchAdmins.get(0).getDesignation() : "Branch Admin",
                    "mustChangePassword", branchAdmins.get(0).getUser().getMustChangePassword()));
            branchDetails.add(branchMap);

            BigDecimal branchPeriodRevenue = sales.stream()
                    .filter(s -> s.getBranch() != null && s.getBranch().getId().equals(branch.getId()))
                    .map(s -> nz(s.getAmount())).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal branchPeriodExpenses = expenses.stream()
                    .filter(e -> e.getBranch() != null && e.getBranch().getId().equals(branch.getId()))
                    .map(e -> nz(e.getAmount())).reduce(BigDecimal.ZERO, BigDecimal::add);
            branchPerformance.add(row(
                    "branchId", branch.getId(), "branchName", branch.getName(),
                    "revenue", branchPeriodRevenue, "expenses", branchPeriodExpenses,
                    "profit", branchPeriodRevenue.subtract(branchPeriodExpenses),
                    "bills", bills.stream().filter(b -> b.getBranch() != null
                            && b.getBranch().getId().equals(branch.getId())).count(),
                    "workers", branchWorkers.size(),
                    "lowStock", branchLowStock));
        }

        Map<String, Object> dashboard = new LinkedHashMap<>();
        dashboard.put("organization", organization);
        dashboard.put("ownerName", actor.user().getName());
        dashboard.put("isShop", isShop(organization.getCategory()));
        dashboard.put("totalBranches", branches.size());
        dashboard.put("branches", branchDetails);
        dashboard.put("admins", admins);
        dashboard.put("totalAdmins", admins.size());
        dashboard.put("totalWorkers", workers.size());
        dashboard.put("totalEmployees", workers.size() + admins.size());
        dashboard.put("totalSuppliers", organization.getId() != null
                ? supplierRepository.findByOrganizationIdOrderByNameAsc(organization.getId()).size() : 0);

        dashboard.put("todaySales", todayRevenue);
        dashboard.put("todayExpenses", todayExpenseTotal);
        dashboard.put("todayBills", bills.stream().filter(b -> b.getCreatedAt() != null
                && b.getCreatedAt().toLocalDate().isEqual(LocalDate.now())).count());
        dashboard.put("todayOrders", branchIds.isEmpty() ? 0L
                : orderRepository.countTodayOrders(branchIds.get(0), LocalDate.now().atStartOfDay()));

        dashboard.put("period", Map.of("from", start.toString(), "to", end.toString()));
        dashboard.put("totalRevenue", totalRevenue);
        dashboard.put("totalExpenses", totalExpenses);
        dashboard.put("estimatedGrossProfit", totalRevenue.subtract(totalExpenses));
        dashboard.put("marginPercent", totalRevenue.signum() == 0 ? BigDecimal.ZERO
                : totalRevenue.subtract(totalExpenses).multiply(BigDecimal.valueOf(100))
                        .divide(totalRevenue, 1, RoundingMode.HALF_UP));
        dashboard.put("totalSales", sales.size());
        dashboard.put("totalBills", bills.size());
        dashboard.put("averageBillValue", bills.isEmpty() ? BigDecimal.ZERO
                : bills.stream().map(b -> nz(b.getTotalAmount())).reduce(BigDecimal.ZERO, BigDecimal::add)
                        .divide(BigDecimal.valueOf(bills.size()), 2, RoundingMode.HALF_UP));

        dashboard.put("totalInventory", inventory.size());
        dashboard.put("lowStockCount", inventory.stream().filter(this::isLowStock).count());
        dashboard.put("criticalStockCount", inventory.stream().filter(this::isCriticalStock).count());
        dashboard.put("inventorySummary", Map.of(
                "items", inventory.size(),
                "lowStock", inventory.stream().filter(this::isLowStock).count(),
                "critical", inventory.stream().filter(this::isCriticalStock).count(),
                "stockValue", inventory.stream().map(i -> nz(i.getQuantity()).multiply(
                        i.getPurchasePrice() != null ? i.getPurchasePrice()
                                : (i.getPrice() != null ? i.getPrice() : BigDecimal.ZERO)))
                        .reduce(BigDecimal.ZERO, BigDecimal::add)));

        dashboard.put("pendingTasks", tasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.PENDING).count());
        dashboard.put("inProgressTasks", tasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.IN_PROGRESS).count());
        dashboard.put("completedTasks", tasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.COMPLETED).count());
        dashboard.put("overdueTasks", tasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.OVERDUE).count());

        dashboard.put("attendanceToday", todayAttendance.stream()
                .filter(a -> a.getStatus() == Attendance.AttendanceStatus.PRESENT
                        || a.getStatus() == Attendance.AttendanceStatus.LATE).count());
        dashboard.put("attendanceSummary", Map.of(
                "present", todayAttendance.stream().filter(a -> a.getStatus() == Attendance.AttendanceStatus.PRESENT).count(),
                "late", todayAttendance.stream().filter(a -> a.getStatus() == Attendance.AttendanceStatus.LATE).count(),
                "absent", todayAttendance.stream().filter(a -> a.getStatus() == Attendance.AttendanceStatus.ABSENT).count(),
                "records", todayAttendance.size(),
                "workforce", workers.size()));

        dashboard.put("revenueTrend", buildTrend(start, end, sales, expenses));
        dashboard.put("branchPerformance", branchPerformance);
        dashboard.put("productPerformance", productPerformance(sales));
        dashboard.put("topSellingItems", topSelling(sales));
        dashboard.put("operationalAlerts", alerts(inventory, tasks, shipments, branches));
        return dashboard;
    }

    public Map<String, Object> getAdminDashboard() {
        checkPasswordChangeRequired(accessControl.currentUserId());
        AccessControlService.Actor actor = accessControl.current();
        Admin admin = adminRepository.findByUserId(actor.userId()).orElse(null);
        if (admin == null || admin.getBranch() == null) return null;
        Branch branch = admin.getBranch();
        Long branchId = branch.getId();
        taskService.markOverdueTasksForBranches(List.of(branchId));

        LocalDate today = LocalDate.now();
        LocalDate monthStart = today.withDayOfMonth(1);
        List<Worker> workers = workerRepository.findByBranchId(branchId);
        List<Task> tasks = taskRepository.findByBranchId(branchId);
        List<Attendance> todayAttendance = attendanceRepository.findByBranchIdAndDate(branchId, today);
        List<Inventory> inventory = inventoryRepository.findByBranchId(branchId);
        List<Sales> todaySales = salesRepository.findByBranchIdAndSaleDateBetween(branchId, today, today);
        List<Sales> monthSales = salesRepository.findByBranchIdAndSaleDateBetween(branchId, monthStart, today);
        List<Expense> todayExpenses = expenseRepository.findByBranchIdAndExpenseDateBetween(branchId, today, today);
        List<Expense> monthExpenses = expenseRepository.findByBranchIdAndExpenseDateBetween(branchId, monthStart, today);
        List<Bill> branchBills = billRepository.findByBranchIdOrderByCreatedAtDesc(branchId);
        List<Bill> monthBills = branchBills.stream().filter(b -> b.getCreatedAt() != null
                && !b.getCreatedAt().toLocalDate().isBefore(monthStart)).toList();
        List<Logistics> shipments = logisticsRepository.findByBranchId(branchId);

        long present = todayAttendance.stream()
                .filter(a -> a.getStatus() == Attendance.AttendanceStatus.PRESENT).count();
        long late = todayAttendance.stream().filter(a -> a.getStatus() == Attendance.AttendanceStatus.LATE).count();
        long completedTasks = tasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.COMPLETED).count();
        long pendingTasks = tasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.PENDING).count();
        long overdueTasks = tasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.OVERDUE).count();

        List<Map<String, Object>> workerPerformance = new ArrayList<>();
        for (Worker worker : workers) {
            List<Task> workerTasks = tasks.stream()
                    .filter(t -> t.getAssignedTo() != null && t.getAssignedTo().getId().equals(worker.getId()))
                    .toList();
            long workerCompleted = workerTasks.stream()
                    .filter(t -> t.getStatus() == Task.TaskStatus.COMPLETED).count();
            workerPerformance.add(row(
                    "workerId", worker.getId(),
                    "name", worker.getUser() != null ? worker.getUser().getName() : "Worker",
                    "designation", worker.getDesignationLabel(),
                    "assigned", workerTasks.size(),
                    "completed", workerCompleted,
                    "overdue", workerTasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.OVERDUE).count(),
                    "completionRate", workerTasks.isEmpty() ? BigDecimal.ZERO
                            : BigDecimal.valueOf(workerCompleted * 100.0 / workerTasks.size())
                                    .setScale(1, RoundingMode.HALF_UP),
                    "presentToday", todayAttendance.stream().anyMatch(a -> a.getWorker() != null
                            && a.getWorker().getId().equals(worker.getId())
                            && (a.getStatus() == Attendance.AttendanceStatus.PRESENT
                            || a.getStatus() == Attendance.AttendanceStatus.LATE))));
        }

        List<Map<String, Object>> shiftAllocation = new ArrayList<>();
        workerShiftRepository.findByDate(today).stream()
                .filter(ws -> ws.getWorker() != null && ws.getWorker().getBranch() != null
                        && ws.getWorker().getBranch().getId().equals(branchId))
                .forEach(ws -> shiftAllocation.add(row(
                        "workerId", ws.getWorker().getId(),
                        "workerName", ws.getWorker().getUser() != null ? ws.getWorker().getUser().getName() : "",
                        "shift", ws.getShift() != null ? ws.getShift().getName() : "",
                        "startTime", ws.getShift() != null ? ws.getShift().getStartTime().toString() : "",
                        "endTime", ws.getShift() != null ? ws.getShift().getEndTime().toString() : "")));

        long deliveriesPending = shipments.stream()
                .filter(s -> s.getStatus() == Logistics.LogisticsStatus.PENDING).count();
        long deliveriesInTransit = shipments.stream()
                .filter(s -> s.getStatus() == Logistics.LogisticsStatus.IN_TRANSIT).count();
        long deliveriesDelayed = shipments.stream()
                .filter(s -> s.getStatus() != Logistics.LogisticsStatus.DELIVERED
                        && s.getExpectedDate() != null && s.getExpectedDate().isBefore(today)).count();

        Map<String, Object> dashboard = new LinkedHashMap<>();
        dashboard.put("branch", row(
                "id", branch.getId(), "name", branch.getName(),
                "branchCode", branch.getBranchCode() != null ? branch.getBranchCode() : "",
                "state", branch.getState() != null ? branch.getState() : "",
                "city", branch.getCity() != null ? branch.getCity() : "",
                "pincode", branch.getPincode() != null ? branch.getPincode() : "",
                "category", branch.getCategory() != null ? branch.getCategory() : "",
                "organizationType", branch.getOrganizationType() != null ? branch.getOrganizationType() : "",
                "location", branch.getLocation() != null ? branch.getLocation() : "",
                "phone", branch.getPhone() != null ? branch.getPhone() : "",
                "address", branch.getAddress() != null ? branch.getAddress() : ""));
        dashboard.put("isShop", isShop(branch.getCategory() != null ? branch.getCategory()
                : (branch.getOrganization() != null ? branch.getOrganization().getCategory() : null)));
        dashboard.put("workerCount", workers.size());
        dashboard.put("activeWorkers", workers.stream().filter(w -> w.getStatus() == Worker.WorkerStatus.ACTIVE).count());
        dashboard.put("attendanceToday", present + late);
        dashboard.put("presentWorkers", present + late);
        dashboard.put("lateWorkers", late);
        dashboard.put("workersAbsent", Math.max(0, workers.size() - present - late));
        dashboard.put("pendingTasks", pendingTasks);
        dashboard.put("completedTasks", completedTasks);
        dashboard.put("overdueTasks", overdueTasks);
        dashboard.put("currentStock", inventory.size());
        dashboard.put("lowStockCount", inventory.stream().filter(this::isLowStock).count());
        dashboard.put("criticalStockCount", inventory.stream().filter(this::isCriticalStock).count());
        dashboard.put("todaySales", sumSales(todaySales));
        dashboard.put("todayExpenses", todayExpenses.stream().map(e -> nz(e.getAmount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        dashboard.put("monthlySales", sumSales(monthSales));
        dashboard.put("monthlyExpenses", monthExpenses.stream().map(e -> nz(e.getAmount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        dashboard.put("monthlyBills", monthBills.size());
        dashboard.put("todayBills", branchBills.stream().filter(b -> b.getCreatedAt() != null
                && b.getCreatedAt().toLocalDate().isEqual(today)).count());
        dashboard.put("unitsSoldToday", todaySales.stream().map(Sales::getQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        dashboard.put("averageBillValue", monthBills.isEmpty() ? BigDecimal.ZERO
                : monthBills.stream().map(b -> nz(b.getTotalAmount())).reduce(BigDecimal.ZERO, BigDecimal::add)
                        .divide(BigDecimal.valueOf(monthBills.size()), 2, RoundingMode.HALF_UP));
        // Recent activity is mapped to plain rows: sending the entities makes Jackson walk
        // Bill -> items -> product -> inventory -> branch -> organization, which produced a
        // response large enough that the browser aborted it (ERR_INCOMPLETE_CHUNKED_ENCODING).
        dashboard.put("recentBills", branchBills.stream().limit(6).map(b -> row(
                "id", b.getId(),
                "billNumber", b.getBillNumber(),
                "customerName", b.getCustomerName(),
                "customerPhone", b.getCustomerPhone(),
                "paymentMethod", b.getPaymentMethod(),
                "totalAmount", nz(b.getTotalAmount()),
                "assistedBy", b.getAssistedBy() != null && b.getAssistedBy().getUser() != null
                        ? row("user", row("name", b.getAssistedBy().getUser().getName())) : null,
                "createdAt", b.getCreatedAt())).toList());
        dashboard.put("topSellingProducts", topSelling(monthSales));
        dashboard.put("workerPerformance", workerPerformance);
        dashboard.put("shiftAllocation", shiftAllocation);
        dashboard.put("salesTrend", buildTrend(monthStart, today, monthSales,
                monthExpenses));
        dashboard.put("inventoryAlerts", inventory.stream().filter(this::isLowStock)
                .sorted(Comparator.comparing(Inventory::getQuantity)).limit(8)
                .map(item -> row("id", item.getId(), "name", item.getName(),
                        "quantity", nz(item.getQuantity()), "unit", item.getUnit(),
                        "minimumStockLevel", item.getMinimumStockLevel()))
                .toList());
        dashboard.put("deliveryTracking", Map.of(
                "pending", deliveriesPending, "inTransit", deliveriesInTransit, "delayed", deliveriesDelayed));
        dashboard.put("recentShipments", shipments.stream()
                .sorted(Comparator.comparing(Logistics::getCreatedAt,
                        Comparator.nullsLast(Comparator.reverseOrder()))).limit(5)
                .map(s -> row("id", s.getId(), "itemName", s.getItemName(),
                        "destination", s.getDestination(),
                        "status", s.getStatus() != null ? s.getStatus().name() : null,
                        "expectedDate", s.getExpectedDate(), "createdAt", s.getCreatedAt()))
                .toList());
        dashboard.put("unreadNotifications", notificationRepository.findByUserIdAndIsReadFalse(actor.userId()).size());

        long todayOrders = orderRepository.countTodayOrders(branchId, today.atStartOfDay());
        dashboard.put("todayOrders", todayOrders);
        dashboard.put("pendingOrders", orderRepository.countByBranchIdAndStatus(branchId, OrderStatus.CREATED));
        dashboard.put("preparingOrders", orderRepository.countByBranchIdAndStatus(branchId, OrderStatus.ACCEPTED)
                + orderRepository.countByBranchIdAndStatus(branchId, OrderStatus.PREPARING));
        dashboard.put("readyOrders", orderRepository.countByBranchIdAndStatus(branchId, OrderStatus.READY));
        dashboard.put("completedOrders", orderRepository.countByBranchIdAndStatus(branchId, OrderStatus.COMPLETED));
        dashboard.put("recentOrders", orderRepository.findByBranchIdOrderByCreatedAtDesc(branchId)
                .stream().limit(6)
                .map(o -> row("id", o.getId(), "orderNumber", o.getOrderNumber(),
                        "tableNumber", o.getTableNumber(), "customerName", o.getCustomerName(),
                        "status", o.getStatus() != null ? o.getStatus().name() : null,
                        "totalAmount", nz(o.getTotalAmount()), "createdAt", o.getCreatedAt(),
                        "items", o.getItems() == null ? List.of() : o.getItems().stream()
                                .map(it -> row("quantity", it.getQuantity(),
                                        "menuItemName", it.getMenuItemName())).toList()))
                .toList());
        List<WorkerIssue> issues = workerIssueRepository.findByBranchIdOrderByCreatedAtDesc(branchId);
        dashboard.put("openIssues", issues.stream()
                .filter(issue -> "OPEN".equalsIgnoreCase(issue.getStatus())).count());
        dashboard.put("recentIssues", issues.stream().limit(5)
                .map(issue -> row("id", issue.getId(), "category", issue.getCategory(),
                        "description", issue.getDescription(), "status", issue.getStatus(),
                        "createdAt", issue.getCreatedAt(),
                        "worker", issue.getWorker() == null ? null : row(
                                "employeeId", issue.getWorker().getEmployeeId(),
                                "designation", issue.getWorker().getDesignationLabel(),
                                "user", issue.getWorker().getUser() != null
                                        ? row("name", issue.getWorker().getUser().getName()) : null)))
                .toList());
        return dashboard;
    }

    public Map<String, Object> getWorkerDashboard() {
        checkPasswordChangeRequired(accessControl.currentUserId());
        AccessControlService.Actor actor = accessControl.current();
        Worker worker = actor.worker();
        if (worker == null) return null;
        if (worker.getBranch() == null) return null;

        taskService.markOverdueTasksForBranches(List.of(worker.getBranch().getId()));
        LocalDate today = LocalDate.now();
        List<Task> assignedTasks = taskRepository.findByAssignedToId(worker.getId()).stream()
                .sorted(Comparator.comparing(Task::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        List<Attendance> history = attendanceRepository.findByWorkerId(worker.getId()).stream()
                .sorted(Comparator.comparing(Attendance::getDate).reversed()).limit(14).toList();
        Attendance todayAttendance = history.stream().filter(a -> a.getDate().equals(today)).findFirst().orElse(null);

        Map<String, Object> workerMap = new LinkedHashMap<>();
        workerMap.put("id", worker.getId());
        workerMap.put("employeeId", worker.getEmployeeId());
        workerMap.put("designation", worker.getDesignation());
        workerMap.put("designationLabel", worker.getDesignationLabel());
        workerMap.put("hireDate", worker.getHireDate());
        workerMap.put("status", worker.getStatus() != null ? worker.getStatus().name() : "ACTIVE");
        workerMap.put("branch", Map.of(
                "id", worker.getBranch().getId(),
                "name", worker.getBranch().getName(),
                "branchCode", worker.getBranch().getBranchCode() != null ? worker.getBranch().getBranchCode() : "",
                "category", worker.getBranch().getCategory() != null ? worker.getBranch().getCategory() : ""));

        List<WorkerShift> todayShifts = workerShiftRepository.findByWorkerIdAndDate(worker.getId(), today);
        List<WorkerShift> upcomingShifts = new ArrayList<>();
        for (int i = 1; i <= 7; i++) {
            upcomingShifts.addAll(workerShiftRepository.findByWorkerIdAndDate(worker.getId(), today.plusDays(i)));
        }

        long workingMinutes = todayAttendance != null
                && todayAttendance.getCheckInTime() != null && todayAttendance.getCheckOutTime() != null
                ? Math.max(0, Duration.between(todayAttendance.getCheckInTime(),
                        todayAttendance.getCheckOutTime()).toMinutes()) : 0;

        Map<String, Object> dashboard = new LinkedHashMap<>();
        dashboard.put("worker", workerMap);
        dashboard.put("assignedTasks", assignedTasks.size());
        dashboard.put("pendingTasks", assignedTasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.PENDING).count());
        dashboard.put("inProgressTasks", assignedTasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.IN_PROGRESS).count());
        dashboard.put("completedTasks", assignedTasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.COMPLETED).count());
        dashboard.put("overdueTasks", assignedTasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.OVERDUE).count());
        dashboard.put("taskList", assignedTasks);
        dashboard.put("todayTasks", assignedTasks.stream()
                .filter(t -> t.getDueDate() != null && t.getDueDate().isEqual(today)).toList());
        dashboard.put("todayAttendance", todayAttendance);
        dashboard.put("attendanceHistory", history.stream().map(a -> Map.of(
                "date", a.getDate().toString(),
                "status", a.getStatus().name(),
                "checkInTime", a.getCheckInTime() != null ? a.getCheckInTime().toString() : "",
                "checkOutTime", a.getCheckOutTime() != null ? a.getCheckOutTime().toString() : "",
                "workingMinutes", a.getCheckInTime() != null && a.getCheckOutTime() != null
                        ? Math.max(0, Duration.between(a.getCheckInTime(), a.getCheckOutTime()).toMinutes()) : 0)).toList());
        dashboard.put("workingMinutesToday", workingMinutes);
        dashboard.put("attendanceRate", history.isEmpty() ? BigDecimal.ZERO
                : BigDecimal.valueOf(history.stream().filter(a -> a.getStatus() == Attendance.AttendanceStatus.PRESENT
                        || a.getStatus() == Attendance.AttendanceStatus.LATE).count() * 100.0 / history.size())
                        .setScale(1, RoundingMode.HALF_UP));
        dashboard.put("todayShift", todayShifts.isEmpty() ? null : todayShifts.get(0).getShift());
        dashboard.put("upcomingShifts", upcomingShifts);
        dashboard.put("unreadNotifications", notificationRepository.findByUserIdAndIsReadFalse(actor.userId()).size());
        dashboard.put("branchInventory", inventoryRepository.findByBranchId(worker.getBranch().getId()));
        dashboard.put("isShop", isShop(worker.getBranch().getCategory() != null
                ? worker.getBranch().getCategory()
                : (worker.getBranch().getOrganization() != null
                        ? worker.getBranch().getOrganization().getCategory() : null)));

        String designation = worker.getDesignation() != null ? worker.getDesignation().toUpperCase() : "";
        if ("CASHIER".equals(designation)) {
            dashboard.put("pendingBills", orderRepository.findByBranchIdAndStatusOrderByCreatedAtDesc(
                    worker.getBranch().getId(), OrderStatus.SERVED));
        }
        dashboard.put("myIssues", List.of());
        return dashboard;
    }

    // ------------------------------------------------------------------ helpers

    private List<Map<String, Object>> buildTrend(LocalDate from, LocalDate to,
                                                 List<Sales> sales, List<Expense> expenses) {
        Map<LocalDate, BigDecimal> revenue = new TreeMap<>();
        Map<LocalDate, BigDecimal> cost = new TreeMap<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            revenue.put(date, BigDecimal.ZERO);
            cost.put(date, BigDecimal.ZERO);
        }
        sales.forEach(s -> {
            if (s.getSaleDate() != null && revenue.containsKey(s.getSaleDate())) {
                revenue.merge(s.getSaleDate(), nz(s.getAmount()), BigDecimal::add);
            }
        });
        expenses.forEach(e -> {
            if (e.getExpenseDate() != null && cost.containsKey(e.getExpenseDate())) {
                cost.merge(e.getExpenseDate(), nz(e.getAmount()), BigDecimal::add);
            }
        });
        return revenue.entrySet().stream()
                .map(e -> row("date", e.getKey().toString(), "revenue", e.getValue(),
                        "expenses", cost.getOrDefault(e.getKey(), BigDecimal.ZERO)))
                .toList();
    }

    private List<Map<String, Object>> topSelling(List<Sales> sales) {
        Map<String, BigDecimal> quantity = new LinkedHashMap<>();
        Map<String, BigDecimal> revenue = new LinkedHashMap<>();
        for (Sales sale : sales) {
            String name = sale.getProductName() != null ? sale.getProductName() : "Unnamed item";
            quantity.merge(name, nz(sale.getQuantity()), BigDecimal::add);
            revenue.merge(name, nz(sale.getAmount()), BigDecimal::add);
        }
        return quantity.entrySet().stream()
                .sorted((a, b) -> b.getValue().compareTo(a.getValue()))
                .limit(8)
                .map(e -> row("name", e.getKey(), "count", e.getValue(),
                        "revenue", revenue.getOrDefault(e.getKey(), BigDecimal.ZERO)))
                .toList();
    }

    private List<Map<String, Object>> productPerformance(List<Sales> sales) {
        Map<String, BigDecimal> revenue = new LinkedHashMap<>();
        Map<String, BigDecimal> quantity = new LinkedHashMap<>();
        sales.forEach(s -> {
            String name = s.getProductName() != null ? s.getProductName() : "Unnamed item";
            revenue.merge(name, nz(s.getAmount()), BigDecimal::add);
            quantity.merge(name, nz(s.getQuantity()), BigDecimal::add);
        });
        return revenue.entrySet().stream()
                .sorted((a, b) -> b.getValue().compareTo(a.getValue()))
                .limit(10)
                .map(e -> row("name", e.getKey(), "revenue", e.getValue(),
                        "quantity", quantity.getOrDefault(e.getKey(), BigDecimal.ZERO)))
                .toList();
    }

    private List<Map<String, Object>> alerts(List<Inventory> inventory, List<Task> tasks,
                                             List<Logistics> shipments, List<Branch> branches) {
        List<Map<String, Object>> alerts = new ArrayList<>();
        inventory.stream().filter(this::isCriticalStock).limit(5).forEach(item ->
                alerts.add(row("type", "INVENTORY", "severity", "CRITICAL",
                        "message", item.getName() + " is below half of its minimum stock level",
                        "branchId", item.getBranch() != null ? item.getBranch().getId() : null,
                        "branchName", item.getBranch() != null ? item.getBranch().getName() : "")));
        tasks.stream().filter(t -> t.getStatus() == Task.TaskStatus.OVERDUE).limit(5).forEach(task ->
                alerts.add(row("type", "TASK", "severity", "HIGH",
                        "message", "Overdue task: " + task.getTitle(),
                        "branchId", task.getBranch() != null ? task.getBranch().getId() : null,
                        "branchName", task.getBranch() != null ? task.getBranch().getName() : "")));
        LocalDate today = LocalDate.now();
        shipments.stream().filter(s -> s.getStatus() != Logistics.LogisticsStatus.DELIVERED
                        && s.getExpectedDate() != null && s.getExpectedDate().isBefore(today))
                .limit(5).forEach(shipment -> alerts.add(row("type", "LOGISTICS", "severity", "HIGH",
                        "message", shipment.getItemName() + " delivery to " + shipment.getDestination() + " is delayed",
                        "branchId", shipment.getBranch() != null ? shipment.getBranch().getId() : null,
                        "branchName", shipment.getBranch() != null ? shipment.getBranch().getName() : "")));
        return alerts;
    }

    private boolean isLowStock(Inventory item) {
        return item.getMinimumStockLevel() != null && item.getQuantity() != null
                && item.getQuantity().compareTo(item.getMinimumStockLevel()) <= 0;
    }

    private boolean isCriticalStock(Inventory item) {
        return item.getMinimumStockLevel() != null && item.getQuantity() != null
                && item.getQuantity().compareTo(item.getMinimumStockLevel()
                        .multiply(BigDecimal.valueOf(0.5))) <= 0;
    }

    private boolean isShop(String category) {
        String value = category != null ? category.toUpperCase() : "SHOPS";
        return !"RESTAURANTS".equals(value) && !"RESTAURANT".equals(value);
    }

    private BigDecimal sumSales(List<Sales> sales) {
        return sales.stream().map(s -> nz(s.getAmount())).reduce(BigDecimal.ZERO, BigDecimal::add);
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
