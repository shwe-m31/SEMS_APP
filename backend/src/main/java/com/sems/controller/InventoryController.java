package com.sems.controller;

import com.sems.entity.Inventory;
import com.sems.entity.InventoryTransaction;
import com.sems.security.AccessControlService;
import com.sems.service.InventoryService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/inventory")
public class InventoryController {

    private final InventoryService inventoryService;
    private final AccessControlService accessControl;

    public InventoryController(InventoryService inventoryService, AccessControlService accessControl) {
        this.inventoryService = inventoryService;
        this.accessControl = accessControl;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'WORKER')")
    public ResponseEntity<List<Inventory>> getAllInventory() {
        return ResponseEntity.ok(inventoryService.getAllAccessibleInventory());
    }

    @GetMapping("/branch/{branchId}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'WORKER')")
    public ResponseEntity<List<Inventory>> getInventoryByBranch(@PathVariable Long branchId) {
        return ResponseEntity.ok(inventoryService.getInventoryByBranch(branchId));
    }

    @GetMapping("/low-stock")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<List<Inventory>> getAllLowStockItems() {
        return ResponseEntity.ok(inventoryService.getAllAccessibleLowStockItems());
    }

    @GetMapping("/low-stock/{branchId}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<List<Inventory>> getLowStockItems(@PathVariable Long branchId) {
        return ResponseEntity.ok(inventoryService.getLowStockItems(branchId));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'WORKER')")
    public ResponseEntity<Inventory> getInventoryById(@PathVariable Long id) {
        return ResponseEntity.ok(inventoryService.getInventoryById(id));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Inventory> createInventory(@RequestBody Map<String, Object> inventoryData) {
        if (inventoryData.get("branchId") == null) {
            throw new IllegalArgumentException("branchId is required");
        }
        Long branchId = accessControl.requireWritableBranch(Long.valueOf(inventoryData.get("branchId").toString()));

        Inventory inventory = new Inventory();
        inventory.setName((String) inventoryData.get("name"));
        if (inventoryData.get("category") == null) {
            throw new IllegalArgumentException("category is required");
        }
        inventory.setCategory(Inventory.InventoryCategory.valueOf(
                inventoryData.get("category").toString().toUpperCase()));
        if (inventoryData.get("quantity") == null) {
            throw new IllegalArgumentException("quantity is required");
        }
        inventory.setQuantity(new BigDecimal(inventoryData.get("quantity").toString()));
        inventory.setUnit(inventoryData.get("unit") != null ? inventoryData.get("unit").toString() : "units");
        inventory.setMinimumStockLevel(inventoryData.get("minimumStockLevel") != null
                ? new BigDecimal(inventoryData.get("minimumStockLevel").toString()) : BigDecimal.TEN);
        if (inventoryData.get("maximumStockLevel") != null) {
            inventory.setMaximumStockLevel(new BigDecimal(inventoryData.get("maximumStockLevel").toString()));
        }
        if (inventoryData.get("expiryDate") != null && !inventoryData.get("expiryDate").toString().isBlank()) {
            inventory.setExpiryDate(LocalDate.parse(inventoryData.get("expiryDate").toString()));
        }
        inventory.setBatchNumber(inventoryData.get("batchNumber") != null
                ? inventoryData.get("batchNumber").toString() : null);
        inventory.setSupplier((String) inventoryData.get("supplier"));
        if (inventoryData.get("price") != null && !inventoryData.get("price").toString().trim().isEmpty()) {
            inventory.setPrice(new BigDecimal(inventoryData.get("price").toString().trim()));
        }
        if (inventoryData.get("purchasePrice") != null && !inventoryData.get("purchasePrice").toString().trim().isEmpty()) {
            inventory.setPurchasePrice(new BigDecimal(inventoryData.get("purchasePrice").toString().trim()));
        }
        if (inventoryData.get("sku") != null) {
            inventory.setSku(inventoryData.get("sku").toString().trim());
        }

        return ResponseEntity.ok(inventoryService.createInventory(inventory, branchId));
    }

    @GetMapping("/transactions")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'WORKER')")
    public ResponseEntity<List<InventoryTransaction>> getAllTransactions() {
        return ResponseEntity.ok(inventoryService.getAllAccessibleTransactions());
    }

    @GetMapping("/transactions/branch/{branchId}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'WORKER')")
    public ResponseEntity<List<InventoryTransaction>> getTransactionsByBranch(@PathVariable Long branchId) {
        return ResponseEntity.ok(inventoryService.getTransactionsByBranch(branchId));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Inventory> updateInventory(@PathVariable Long id, @RequestBody Inventory inventory) {
        return ResponseEntity.ok(inventoryService.updateInventory(id, inventory));
    }

    @PatchMapping("/{id}/stock")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Inventory> updateStock(@PathVariable Long id, @RequestBody Map<String, Object> stockData) {
        if (stockData.get("quantityChange") == null) {
            throw new IllegalArgumentException("quantityChange is required");
        }
        String notes = stockData.get("notes") != null ? stockData.get("notes").toString() : null;
        return ResponseEntity.ok(inventoryService.updateStock(
                id, new BigDecimal(stockData.get("quantityChange").toString()), notes));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Void> deleteInventory(@PathVariable Long id) {
        inventoryService.deleteInventory(id);
        return ResponseEntity.ok().build();
    }
}
