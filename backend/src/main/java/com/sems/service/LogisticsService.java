package com.sems.service;

import com.sems.entity.Branch;
import com.sems.entity.Inventory;
import com.sems.entity.Logistics;
import com.sems.repository.BranchRepository;
import com.sems.repository.InventoryRepository;
import com.sems.repository.LogisticsRepository;
import com.sems.security.AccessControlService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class LogisticsService {

    private final LogisticsRepository logisticsRepository;
    private final BranchRepository branchRepository;
    private final InventoryRepository inventoryRepository;
    private final InventoryService inventoryService;
    private final AccessControlService accessControl;

    public LogisticsService(LogisticsRepository logisticsRepository, BranchRepository branchRepository,
                            InventoryRepository inventoryRepository,
                            InventoryService inventoryService,
                            AccessControlService accessControl) {
        this.logisticsRepository = logisticsRepository;
        this.branchRepository = branchRepository;
        this.inventoryRepository = inventoryRepository;
        this.inventoryService = inventoryService;
        this.accessControl = accessControl;
    }

    public List<Logistics> getLogisticsByBranch(Long branchId) {
        return logisticsRepository.findByBranchId(branchId);
    }

    public List<Logistics> getLogisticsByBranchAndStatus(Long branchId, Logistics.LogisticsStatus status) {
        return logisticsRepository.findByBranchIdAndStatus(branchId, status);
    }

    public Logistics getLogisticsById(Long id) {
        return logisticsRepository.findById(id).orElse(null);
    }

    @Transactional
    public Logistics createLogistics(Logistics logistics, Long branchId) {
        Branch branch = branchRepository.findById(branchId).orElse(null);
        if (branch == null) return null;

        logistics.setBranch(branch);
        if (logistics.getStatus() == null) {
            logistics.setStatus(Logistics.LogisticsStatus.PENDING);
        }
        return logisticsRepository.save(logistics);
    }

    /**
     * Dispatch: for a branch-to-branch transfer the goods leave the source branch's stock here.
     * Supplier deliveries have no source branch, so no stock is deducted until they are received.
     */
    @Transactional
    public Logistics dispatch(Long id) {
        Logistics shipment = requireShipment(id);
        if (shipment.getStatus() != Logistics.LogisticsStatus.PENDING) {
            throw new IllegalStateException("Only pending shipments can be dispatched");
        }
        if (shipment.getSourceBranchId() != null) {
            Inventory source = inventoryRepository
                    .findFirstByBranchIdAndNameIgnoreCase(shipment.getSourceBranchId(), shipment.getItemName())
                    .orElseThrow(() -> new IllegalStateException(
                            "The source branch has no stock item named " + shipment.getItemName()));
            BigDecimal available = source.getQuantity() != null ? source.getQuantity() : BigDecimal.ZERO;
            if (available.compareTo(shipment.getQuantity()) < 0) {
                throw new IllegalStateException("Insufficient stock at the source branch for " + shipment.getItemName());
            }
            inventoryService.updateStock(source.getId(), shipment.getQuantity().negate());
        }
        shipment.setStatus(Logistics.LogisticsStatus.IN_TRANSIT);
        return logisticsRepository.save(shipment);
    }

    /** Receive: goods arrive at the owning/destination branch and enter its inventory. */
    @Transactional
    public Logistics receive(Long id) {
        Logistics shipment = requireShipment(id);
        if (shipment.getStatus() != Logistics.LogisticsStatus.IN_TRANSIT) {
            throw new IllegalStateException("Only in-transit shipments can be received");
        }
        Branch destinationBranch = shipment.getBranch();
        Optional<Inventory> existing = inventoryRepository
                .findFirstByBranchIdAndNameIgnoreCase(destinationBranch.getId(), shipment.getItemName());
        if (existing.isPresent()) {
            inventoryService.updateStock(existing.get().getId(), shipment.getQuantity());
        } else {
            Inventory created = new Inventory();
            created.setName(shipment.getItemName());
            created.setCategory(Inventory.InventoryCategory.PRODUCT);
            created.setQuantity(shipment.getQuantity());
            created.setUnit(shipment.getUnit() != null ? shipment.getUnit() : "pcs");
            created.setMinimumStockLevel(BigDecimal.ZERO);
            created.setPrice(BigDecimal.ZERO);
            created.setPurchasePrice(BigDecimal.ZERO);
            inventoryService.createInventory(created, destinationBranch.getId());
        }
        shipment.setStatus(Logistics.LogisticsStatus.DELIVERED);
        shipment.setActualDate(LocalDate.now());
        return logisticsRepository.save(shipment);
    }

    private Logistics requireShipment(Long id) {
        Logistics shipment = logisticsRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Shipment not found"));
        accessControl.checkBranch(shipment.getBranch().getId());
        return shipment;
    }

    @Transactional
    public Logistics updateLogistics(Long id, Logistics logisticsDetails) {
        Logistics logistics = logisticsRepository.findById(id).orElse(null);
        if (logistics == null) return null;

        logistics.setItemName(logisticsDetails.getItemName());
        logistics.setSource(logisticsDetails.getSource());
        logistics.setDestination(logisticsDetails.getDestination());
        logistics.setQuantity(logisticsDetails.getQuantity());
        logistics.setUnit(logisticsDetails.getUnit());
        logistics.setStatus(logisticsDetails.getStatus());
        logistics.setExpectedDate(logisticsDetails.getExpectedDate());
        logistics.setActualDate(logisticsDetails.getActualDate());
        logistics.setNotes(logisticsDetails.getNotes());

        return logisticsRepository.save(logistics);
    }

    @Transactional
    public void deleteLogistics(Long id) {
        Logistics shipment = logisticsRepository.findById(id).orElse(null);
        if (shipment != null && shipment.getStatus() == Logistics.LogisticsStatus.DELIVERED) {
            throw new IllegalStateException("Delivered shipments cannot be deleted; they are part of the stock ledger");
        }
        logisticsRepository.deleteById(id);
    }
}
