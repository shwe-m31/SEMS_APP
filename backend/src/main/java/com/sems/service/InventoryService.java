package com.sems.service;

import com.sems.entity.Branch;
import com.sems.entity.Inventory;
import com.sems.entity.InventoryTransaction;
import com.sems.entity.Notification;
import com.sems.realtime.RealtimeHub;
import com.sems.repository.AdminRepository;
import com.sems.repository.BranchRepository;
import com.sems.repository.InventoryRepository;
import com.sems.repository.InventoryTransactionRepository;
import com.sems.security.AccessControlService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class InventoryService {

    private final InventoryRepository inventoryRepository;
    private final InventoryTransactionRepository transactionRepository;
    private final BranchRepository branchRepository;
    private final AdminRepository adminRepository;
    private final AccessControlService accessControl;
    private final NotificationService notificationService;
    private final RealtimeHub realtimeHub;

    public InventoryService(InventoryRepository inventoryRepository,
                            InventoryTransactionRepository transactionRepository,
                            BranchRepository branchRepository,
                            AdminRepository adminRepository,
                            AccessControlService accessControl,
                            NotificationService notificationService,
                            RealtimeHub realtimeHub) {
        this.inventoryRepository = inventoryRepository;
        this.transactionRepository = transactionRepository;
        this.branchRepository = branchRepository;
        this.adminRepository = adminRepository;
        this.accessControl = accessControl;
        this.notificationService = notificationService;
        this.realtimeHub = realtimeHub;
    }

    public List<Inventory> getInventoryByBranch(Long branchId) {
        accessControl.checkBranch(branchId);
        return inventoryRepository.findByBranchId(branchId);
    }

    public List<Inventory> getAllAccessibleInventory() {
        List<Long> branchIds = accessControl.resolveBranches(null).stream()
                .map(Branch::getId).toList();
        if (branchIds.isEmpty()) return List.of();
        return inventoryRepository.findByBranchIdIn(branchIds);
    }

    public List<Inventory> getLowStockItems(Long branchId) {
        accessControl.checkBranch(branchId);
        return inventoryRepository.findByBranchIdAndQuantityLessThanMinimumStockLevel(branchId);
    }

    public List<Inventory> getAllAccessibleLowStockItems() {
        List<Long> branchIds = accessControl.resolveBranches(null).stream()
                .map(Branch::getId).toList();
        if (branchIds.isEmpty()) return List.of();
        return inventoryRepository.findLowStockByBranchIdIn(branchIds);
    }

    public Inventory getInventoryById(Long id) {
        Inventory inventory = requireInventory(id);
        accessControl.checkBranch(inventory.getBranch().getId());
        return inventory;
    }

    public List<InventoryTransaction> getTransactionsByBranch(Long branchId) {
        accessControl.checkBranch(branchId);
        return transactionRepository.findByBranchIdOrderByCreatedAtDesc(branchId);
    }

    public List<InventoryTransaction> getAllAccessibleTransactions() {
        List<Long> branchIds = accessControl.resolveBranches(null).stream()
                .map(Branch::getId).toList();
        if (branchIds.isEmpty()) return List.of();
        return transactionRepository.findByBranchIdInOrderByCreatedAtDesc(branchIds);
    }

    @Transactional
    public Inventory createInventory(Inventory inventory, Long branchId) {
        Branch branch = accessControl.checkBranch(branchId);
        if (inventory.getName() == null || inventory.getName().isBlank()) {
            throw new IllegalArgumentException("Inventory item name is required");
        }
        if (inventory.getQuantity() != null && inventory.getQuantity().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Quantity cannot be negative");
        }
        if (inventory.getMinimumStockLevel() != null && inventory.getMinimumStockLevel().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Minimum stock level cannot be negative");
        }

        inventory.setBranch(branch);
        inventory.setLastUpdated(LocalDateTime.now());
        if (inventory.getMinimumStockLevel() == null) inventory.setMinimumStockLevel(BigDecimal.TEN);
        Inventory saved = inventoryRepository.save(inventory);

        if (saved.getQuantity() != null && saved.getQuantity().compareTo(BigDecimal.ZERO) > 0) {
            InventoryTransaction tx = new InventoryTransaction();
            tx.setInventory(saved);
            tx.setBranch(branch);
            tx.setTransactionType(InventoryTransaction.TransactionType.ADD);
            tx.setQuantity(saved.getQuantity());
            tx.setPreviousQuantity(BigDecimal.ZERO);
            tx.setNewQuantity(saved.getQuantity());
            tx.setNotes("Initial stock setup for " + saved.getName());
            tx.setCreatedBy(accessControl.currentUserId());
            transactionRepository.save(tx);
        }
        publishLowStockIfNeeded(saved);
        broadcast(saved, "INVENTORY_UPDATED");
        return saved;
    }

    @Transactional
    public Inventory updateInventory(Long id, Inventory inventoryDetails) {
        Inventory inventory = requireInventory(id);
        accessControl.checkBranch(inventory.getBranch().getId());

        BigDecimal prevQty = inventory.getQuantity() != null ? inventory.getQuantity() : BigDecimal.ZERO;
        BigDecimal newQty = inventoryDetails.getQuantity() != null ? inventoryDetails.getQuantity() : prevQty;
        if (newQty.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Quantity cannot be negative");
        }
        if (inventoryDetails.getName() != null) inventory.setName(inventoryDetails.getName());
        if (inventoryDetails.getCategory() != null) inventory.setCategory(inventoryDetails.getCategory());
        inventory.setQuantity(newQty);
        if (inventoryDetails.getUnit() != null) inventory.setUnit(inventoryDetails.getUnit());
        if (inventoryDetails.getMinimumStockLevel() != null) inventory.setMinimumStockLevel(inventoryDetails.getMinimumStockLevel());
        if (inventoryDetails.getMaximumStockLevel() != null) inventory.setMaximumStockLevel(inventoryDetails.getMaximumStockLevel());
        if (inventoryDetails.getExpiryDate() != null) inventory.setExpiryDate(inventoryDetails.getExpiryDate());
        if (inventoryDetails.getBatchNumber() != null) inventory.setBatchNumber(inventoryDetails.getBatchNumber());
        if (inventoryDetails.getSupplier() != null) inventory.setSupplier(inventoryDetails.getSupplier());
        if (inventoryDetails.getSupplierId() != null) inventory.setSupplierId(inventoryDetails.getSupplierId());
        if (inventoryDetails.getPrice() != null) inventory.setPrice(inventoryDetails.getPrice());
        if (inventoryDetails.getPurchasePrice() != null) inventory.setPurchasePrice(inventoryDetails.getPurchasePrice());
        if (inventoryDetails.getSku() != null) inventory.setSku(inventoryDetails.getSku());
        inventory.setLastUpdated(LocalDateTime.now());

        Inventory saved = inventoryRepository.save(inventory);

        if (prevQty.compareTo(newQty) != 0) {
            InventoryTransaction tx = new InventoryTransaction();
            tx.setInventory(saved);
            tx.setBranch(saved.getBranch());
            tx.setTransactionType(newQty.compareTo(prevQty) > 0
                    ? InventoryTransaction.TransactionType.ADD : InventoryTransaction.TransactionType.REMOVE);
            tx.setQuantity(newQty.subtract(prevQty).abs());
            tx.setPreviousQuantity(prevQty);
            tx.setNewQuantity(newQty);
            tx.setNotes("Inventory updated via management console");
            tx.setCreatedBy(accessControl.currentUserId());
            transactionRepository.save(tx);
        }
        publishLowStockIfNeeded(saved);
        broadcast(saved, "INVENTORY_UPDATED");
        return saved;
    }

    @Transactional
    public Inventory updateStock(Long id, BigDecimal quantityChange) {
        return updateStock(id, quantityChange, null);
    }

    @Transactional
    public Inventory updateStock(Long id, BigDecimal quantityChange, String notes) {
        Inventory inventory = requireInventory(id);
        accessControl.checkBranch(inventory.getBranch().getId());
        if (quantityChange == null || quantityChange.compareTo(BigDecimal.ZERO) == 0) {
            throw new IllegalArgumentException("Quantity change must be non-zero");
        }

        BigDecimal prevQty = inventory.getQuantity() != null ? inventory.getQuantity() : BigDecimal.ZERO;
        BigDecimal newQuantity = prevQty.add(quantityChange);
        if (newQuantity.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalStateException("Insufficient stock. Cannot reduce below 0.");
        }
        inventory.setQuantity(newQuantity);
        inventory.setLastUpdated(LocalDateTime.now());
        Inventory saved = inventoryRepository.save(inventory);

        InventoryTransaction tx = new InventoryTransaction();
        tx.setInventory(saved);
        tx.setBranch(saved.getBranch());
        tx.setTransactionType(quantityChange.compareTo(BigDecimal.ZERO) >= 0
                ? InventoryTransaction.TransactionType.ADD : InventoryTransaction.TransactionType.REMOVE);
        tx.setQuantity(quantityChange.abs());
        tx.setPreviousQuantity(prevQty);
        tx.setNewQuantity(newQuantity);
        String defaultNote = "Manual stock adjustment: " + (quantityChange.compareTo(BigDecimal.ZERO) >= 0 ? "+" : "") + quantityChange;
        tx.setNotes(notes != null && !notes.isBlank() ? notes.trim() : defaultNote);
        tx.setCreatedBy(accessControl.currentUserId());
        transactionRepository.save(tx);

        publishLowStockIfNeeded(saved);
        broadcast(saved, "INVENTORY_UPDATED");
        return saved;
    }

    @Transactional
    public void deleteInventory(Long id) {
        Inventory inventory = requireInventory(id);
        accessControl.checkBranch(inventory.getBranch().getId());
        if (accessControl.current().isWorker()) {
            throw new AccessDeniedException("Workers cannot delete inventory");
        }
        inventoryRepository.delete(inventory);
    }

    private Inventory requireInventory(Long id) {
        return inventoryRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Inventory item not found"));
    }

    private void publishLowStockIfNeeded(Inventory inventory) {
        if (inventory.getMinimumStockLevel() == null) return;
        if (inventory.getQuantity().compareTo(inventory.getMinimumStockLevel()) > 0) return;

        Notification.NotificationType type = inventory.getQuantity().compareTo(
                inventory.getMinimumStockLevel().multiply(BigDecimal.valueOf(0.5))) <= 0
                ? Notification.NotificationType.CRITICAL_STOCK
                : Notification.NotificationType.LOW_STOCK;
        String title = (type == Notification.NotificationType.CRITICAL_STOCK ? "Critical stock: " : "Low stock: ")
                + inventory.getName();

        List<Long> recipients = new ArrayList<>();
        adminRepository.findByBranchId(inventory.getBranch().getId())
                .forEach(a -> recipients.add(a.getUser().getId()));
        Branch branch = inventory.getBranch();
        if (branch.getOrganization() != null && branch.getOrganization().getOwner() != null) {
            recipients.add(branch.getOrganization().getOwner().getId());
        }
        for (Long userId : recipients) {
            notificationService.createNotification(userId, branch.getId(), type, title,
                    "Remaining " + inventory.getQuantity() + " " + inventory.getUnit()
                            + " (minimum " + inventory.getMinimumStockLevel() + ")");
        }
    }

    private void broadcast(Inventory inventory, String event) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("inventoryId", inventory.getId());
        payload.put("name", inventory.getName());
        payload.put("quantity", inventory.getQuantity());
        payload.put("minimumStockLevel", inventory.getMinimumStockLevel());
        payload.put("branchId", inventory.getBranch().getId());
        realtimeHub.publishToUsers(recipients(inventory.getBranch().getId()), event, payload);
    }

    private List<Long> recipients(Long branchId) {
        Branch branch = branchRepository.findById(branchId).orElse(null);
        List<Long> ids = new ArrayList<>();
        adminRepository.findByBranchId(branchId).forEach(a -> ids.add(a.getUser().getId()));
        if (branch != null && branch.getOrganization() != null && branch.getOrganization().getOwner() != null) {
            ids.add(branch.getOrganization().getOwner().getId());
        }
        return ids;
    }
}
