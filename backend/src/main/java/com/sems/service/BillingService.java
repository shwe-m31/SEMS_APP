package com.sems.service;

import com.sems.entity.*;
import com.sems.realtime.RealtimeHub;
import com.sems.repository.*;
import com.sems.security.AccessControlService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class BillingService {

    private final BillRepository billRepository;
    private final BranchRepository branchRepository;
    private final ProductRepository productRepository;
    private final SalesRepository salesRepository;
    private final InventoryRepository inventoryRepository;
    private final InventoryTransactionRepository transactionRepository;
    private final WorkerRepository workerRepository;
    private final AdminRepository adminRepository;
    private final NotificationService notificationService;
    private final AccessControlService accessControl;
    private final RealtimeHub realtimeHub;

    @Value("${sems.billing.default-tax-rate:5}")
    private BigDecimal defaultTaxRate;

    public BillingService(BillRepository billRepository, BranchRepository branchRepository,
                          ProductRepository productRepository, SalesRepository salesRepository,
                          InventoryRepository inventoryRepository,
                          InventoryTransactionRepository transactionRepository,
                          WorkerRepository workerRepository,
                          AdminRepository adminRepository,
                          NotificationService notificationService,
                          AccessControlService accessControl,
                          RealtimeHub realtimeHub) {
        this.billRepository = billRepository;
        this.branchRepository = branchRepository;
        this.productRepository = productRepository;
        this.salesRepository = salesRepository;
        this.inventoryRepository = inventoryRepository;
        this.transactionRepository = transactionRepository;
        this.workerRepository = workerRepository;
        this.adminRepository = adminRepository;
        this.notificationService = notificationService;
        this.accessControl = accessControl;
        this.realtimeHub = realtimeHub;
    }

    public List<Bill> getBillsByBranch(Long branchId) {
        accessControl.checkBranch(branchId);
        return billRepository.findByBranchIdOrderByCreatedAtDesc(branchId);
    }

    public List<Bill> getAllAccessibleBills() {
        List<Long> branchIds = accessControl.resolveBranches(null).stream()
                .map(Branch::getId).toList();
        if (branchIds.isEmpty()) return List.of();
        return billRepository.findByBranchIdInOrderByCreatedAtDesc(branchIds);
    }

    public Bill getBillById(Long id) {
        Bill bill = billRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Bill not found"));
        accessControl.checkBranch(bill.getBranch().getId());
        return bill;
    }

    @Transactional(rollbackFor = Exception.class)
    public Bill createBill(Bill bill, Long branchId, List<BillItem> items, Long assistedByWorkerId) {
        Branch branch = branchRepository.findById(branchId)
                .orElseThrow(() -> new IllegalArgumentException("Branch with ID " + branchId + " does not exist"));

        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("Bill must contain at least one item");
        }
        if (bill.getDiscount() != null && bill.getDiscount().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Discount cannot be negative");
        }

        if (assistedByWorkerId != null) {
            Worker worker = workerRepository.findById(assistedByWorkerId).orElse(null);
            if (worker != null && branchId.equals(worker.getBranch().getId())) {
                bill.setAssistedBy(worker);
            }
        }

        bill.setBranch(branch);
        if (bill.getBillNumber() == null || bill.getBillNumber().trim().isEmpty()) {
            bill.setBillNumber("BILL-" + LocalDate.now().getYear() + "-" + branch.getId() + "-"
                    + System.currentTimeMillis());
        }
        if (bill.getBillNumber().length() > 50) {
            throw new IllegalArgumentException("Bill number is too long");
        }
        if (bill.getDiscount() == null) bill.setDiscount(BigDecimal.ZERO);
        if (bill.getTax() == null) bill.setTax(BigDecimal.ZERO);

        // -------- 1. STRICT STOCK VALIDATION (no writes yet) --------
        List<Inventory> resolvedInventories = new ArrayList<>();
        List<Inventory> allBranchInventories = inventoryRepository.findByBranchId(branchId);

        for (BillItem item : items) {
            if (item.getProductName() == null || item.getProductName().trim().isEmpty()) {
                throw new IllegalArgumentException("Every line item requires a product name");
            }
            if (item.getQuantity() == null || item.getQuantity().compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("Item quantity must be greater than zero for " + item.getProductName());
            }

            Inventory targetInv = null;
            if (item.getInventoryId() != null) {
                targetInv = inventoryRepository.findById(item.getInventoryId()).orElse(null);
                if (targetInv != null && !branchId.equals(targetInv.getBranch().getId())) {
                    throw new AccessDeniedException("Bill item refers to inventory outside this branch");
                }
            }
            if (targetInv == null) {
                for (Inventory inv : allBranchInventories) {
                    if (inv.getName().equalsIgnoreCase(item.getProductName().trim())) {
                        targetInv = inv;
                        break;
                    }
                }
            }

            if (targetInv != null) {
                BigDecimal currentStock = targetInv.getQuantity() != null ? targetInv.getQuantity() : BigDecimal.ZERO;
                if (currentStock.compareTo(item.getQuantity()) < 0) {
                    throw new IllegalStateException("Insufficient stock for '" + targetInv.getName()
                            + "'. Available: " + currentStock + ", requested: " + item.getQuantity());
                }
                if ((item.getPrice() == null || item.getPrice().compareTo(BigDecimal.ZERO) == 0)
                        && targetInv.getPrice() != null && targetInv.getPrice().compareTo(BigDecimal.ZERO) > 0) {
                    item.setPrice(targetInv.getPrice());
                }
                item.setInventoryId(targetInv.getId());
                resolvedInventories.add(targetInv);
            } else {
                resolvedInventories.add(null);
            }

            if (item.getPrice() == null) item.setPrice(BigDecimal.ZERO);
        }

        // -------- 2. ATOMIC WRITE PHASE --------
        BigDecimal subtotal = BigDecimal.ZERO;
        for (int i = 0; i < items.size(); i++) {
            BillItem item = items.get(i);
            Inventory targetInv = resolvedInventories.get(i);

            item.setBill(bill);
            item.setTotal(item.getPrice().multiply(item.getQuantity()));
            subtotal = subtotal.add(item.getTotal());

            if (targetInv != null) {
                BigDecimal prevQty = targetInv.getQuantity() != null ? targetInv.getQuantity() : BigDecimal.ZERO;
                BigDecimal newQty = prevQty.subtract(item.getQuantity());
                targetInv.setQuantity(newQty);
                targetInv.setLastUpdated(LocalDateTime.now());
                inventoryRepository.save(targetInv);

                InventoryTransaction tx = new InventoryTransaction();
                tx.setInventory(targetInv);
                tx.setBranch(branch);
                tx.setTransactionType(InventoryTransaction.TransactionType.REMOVE);
                tx.setQuantity(item.getQuantity());
                tx.setPreviousQuantity(prevQty);
                tx.setNewQuantity(newQty);
                tx.setNotes("Sale via Bill #" + bill.getBillNumber()
                        + (bill.getCustomerName() != null ? " (" + bill.getCustomerName() + ")" : ""));
                tx.setCreatedBy(bill.getCreatedBy());
                transactionRepository.save(tx);
            }

            Sales sales = new Sales();
            sales.setBranch(branch);
            sales.setBill(bill);
            sales.setProduct(item.getProduct());
            sales.setProductName(item.getProductName());
            sales.setQuantity(item.getQuantity());
            sales.setAmount(item.getTotal());
            sales.setSaleDate(LocalDate.now());
            salesRepository.save(sales);
        }

        bill.setSubtotal(subtotal);
        if ((bill.getTax() == null || bill.getTax().compareTo(BigDecimal.ZERO) == 0)
                && defaultTaxRate != null && defaultTaxRate.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal taxable = subtotal.subtract(bill.getDiscount()).max(BigDecimal.ZERO);
            bill.setTax(taxable.multiply(defaultTaxRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP));
        }
        bill.setTotalAmount(subtotal.subtract(bill.getDiscount()).add(bill.getTax()));
        if (bill.getTotalAmount().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Bill total cannot be negative");
        }
        bill.setItems(items);

        Bill saved = billRepository.save(bill);

        // -------- 3. CROSS-MODULE EFFECTS --------
        String message = "Bill " + saved.getBillNumber() + " · ₹"
                + saved.getTotalAmount().setScale(2, RoundingMode.HALF_UP) + " · "
                + saved.getPaymentMethod();
        List<Long> recipients = new ArrayList<>();
        adminRepository.findByBranchId(branchId).forEach(a -> {
            recipients.add(a.getUser().getId());
            notificationService.createNotification(a.getUser().getId(), branchId,
                    Notification.NotificationType.BILLING_UPDATE,
                    saved.getTotalAmount().compareTo(BigDecimal.valueOf(10000)) >= 0
                            ? "High-value sale recorded" : "New sale recorded",
                    message);
        });
        if (branch.getOrganization() != null && branch.getOrganization().getOwner() != null) {
            Long ownerId = branch.getOrganization().getOwner().getId();
            recipients.add(ownerId);
            notificationService.createNotification(ownerId, branchId,
                    Notification.NotificationType.BILLING_UPDATE, "Sale recorded at " + branch.getName(), message);
        }

        // Low-stock alerts are generated from the post-sale stock level.
        for (Inventory inv : inventoryRepository.findByBranchId(branchId)) {
            if (inv.getMinimumStockLevel() != null && inv.getQuantity().compareTo(inv.getMinimumStockLevel()) <= 0) {
                Notification.NotificationType type = inv.getQuantity().compareTo(
                        inv.getMinimumStockLevel().multiply(BigDecimal.valueOf(0.5))) <= 0
                        ? Notification.NotificationType.CRITICAL_STOCK
                        : Notification.NotificationType.LOW_STOCK;
                for (Long userId : recipients) {
                    notificationService.createNotification(userId, branchId, type,
                            ("CRITICAL".equals(type.name()) ? "Critical stock: " : "Low stock: ") + inv.getName(),
                            "Remaining " + inv.getQuantity() + " " + inv.getUnit()
                                    + " (minimum " + inv.getMinimumStockLevel() + ")");
                }
            }
        }

        Map<String, Object> payload = new HashMap<>();
        payload.put("billId", saved.getId());
        payload.put("billNumber", saved.getBillNumber());
        payload.put("totalAmount", saved.getTotalAmount());
        payload.put("branchId", branchId);
        payload.put("createdAt", LocalDateTime.now().toString());
        realtimeHub.publishToUsers(recipients, "SALE_CREATED", payload);
        realtimeHub.publishToUsers(recipients, "INVENTORY_UPDATED", Map.of("branchId", branchId));

        return saved;
    }

    @Transactional
    public Bill createBill(Bill bill, Long branchId, List<BillItem> items) {
        return createBill(bill, branchId, items, null);
    }

    /**
     * Reverses stock and sales before deleting a bill so the ledger stays consistent.
     */
    @Transactional
    public void deleteBill(Long id) {
        Bill bill = getBillById(id);
        Long branchId = bill.getBranch().getId();
        AccessControlService.Actor actor = accessControl.current();
        if (actor.isWorker()) {
            throw new AccessDeniedException("Workers cannot delete bills");
        }

        for (BillItem item : bill.getItems()) {
            if (item.getInventoryId() == null) continue;
            Inventory inv = inventoryRepository.findById(item.getInventoryId()).orElse(null);
            if (inv == null || !inv.getBranch().getId().equals(branchId)) continue;

            BigDecimal prev = inv.getQuantity() != null ? inv.getQuantity() : BigDecimal.ZERO;
            BigDecimal restored = prev.add(item.getQuantity());
            inv.setQuantity(restored);
            inv.setLastUpdated(LocalDateTime.now());
            inventoryRepository.save(inv);

            InventoryTransaction tx = new InventoryTransaction();
            tx.setInventory(inv);
            tx.setBranch(inv.getBranch());
            tx.setTransactionType(InventoryTransaction.TransactionType.ADD);
            tx.setQuantity(item.getQuantity());
            tx.setPreviousQuantity(prev);
            tx.setNewQuantity(restored);
            tx.setNotes("Stock restored for deleted bill " + bill.getBillNumber());
            tx.setCreatedBy(actor.userId());
            transactionRepository.save(tx);
        }

        List<Sales> linkedSales = salesRepository.findByBillId(id);
        salesRepository.deleteAll(linkedSales);

        bill.getItems().clear();
        billRepository.save(bill);
        billRepository.delete(bill);
    }
}
