package com.sems.controller;

import com.sems.entity.Bill;
import com.sems.entity.BillItem;
import com.sems.security.AccessControlService;
import com.sems.service.BillingService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/billing")
public class BillingController {

    private final BillingService billingService;
    private final AccessControlService accessControl;

    public BillingController(BillingService billingService, AccessControlService accessControl) {
        this.billingService = billingService;
        this.accessControl = accessControl;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'WORKER')")
    public ResponseEntity<List<Bill>> getAllBills() {
        return ResponseEntity.ok(billingService.getAllAccessibleBills());
    }

    @GetMapping("/branch/{branchId}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'WORKER')")
    public ResponseEntity<List<Bill>> getBillsByBranch(@PathVariable Long branchId) {
        return ResponseEntity.ok(billingService.getBillsByBranch(branchId));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'WORKER')")
    public ResponseEntity<Bill> getBillById(@PathVariable Long id) {
        return ResponseEntity.ok(billingService.getBillById(id));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'WORKER')")
    public ResponseEntity<Bill> createBill(@RequestBody Map<String, Object> billData) {
        Long requestedBranchId = billData.get("branchId") != null
                ? Long.valueOf(billData.get("branchId").toString()) : null;
        Long effectiveBranchId = accessControl.requireWritableBranch(requestedBranchId);
        Long currentUserId = accessControl.currentUserId();

        Bill bill = new Bill();
        bill.setCustomerName((String) billData.get("customerName"));
        bill.setCustomerPhone((String) billData.get("customerPhone"));
        bill.setDiscount(billData.get("discount") != null
                ? new BigDecimal(billData.get("discount").toString()) : BigDecimal.ZERO);
        bill.setTax(billData.get("tax") != null
                ? new BigDecimal(billData.get("tax").toString()) : BigDecimal.ZERO);
        bill.setPaymentMethod(billData.get("paymentMethod") != null
                ? billData.get("paymentMethod").toString() : "CASH");
        bill.setCreatedBy(currentUserId);

        Long assistedByWorkerId = null;
        if (billData.get("assistedByWorkerId") != null
                && !billData.get("assistedByWorkerId").toString().trim().isEmpty()) {
            assistedByWorkerId = Long.valueOf(billData.get("assistedByWorkerId").toString().trim());
            accessControl.checkWorker(assistedByWorkerId);
        }

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> itemsData = (List<Map<String, Object>>) billData.get("items");
        if (itemsData == null || itemsData.isEmpty()) {
            throw new IllegalArgumentException("Bill must contain at least one item");
        }

        List<BillItem> items = new ArrayList<>();
        for (Map<String, Object> itemData : itemsData) {
            if (itemData.get("quantity") == null) {
                throw new IllegalArgumentException("Every bill item requires a quantity");
            }
            BillItem item = new BillItem();
            item.setProductName(itemData.get("productName") != null
                    ? itemData.get("productName").toString() : null);
            item.setQuantity(new BigDecimal(itemData.get("quantity").toString()));
            item.setPrice(itemData.get("price") != null
                    ? new BigDecimal(itemData.get("price").toString()) : BigDecimal.ZERO);
            if (itemData.get("inventoryId") != null && !itemData.get("inventoryId").toString().trim().isEmpty()) {
                item.setInventoryId(Long.valueOf(itemData.get("inventoryId").toString().trim()));
            }
            items.add(item);
        }

        Bill createdBill = billingService.createBill(bill, effectiveBranchId, items, assistedByWorkerId);
        return ResponseEntity.ok(createdBill);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Void> deleteBill(@PathVariable Long id) {
        billingService.deleteBill(id);
        return ResponseEntity.ok().build();
    }
}
