package com.sems.repository;

import com.sems.entity.Supplier;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SupplierRepository extends JpaRepository<Supplier, Long> {
    List<Supplier> findByOrganizationIdOrderByNameAsc(Long organizationId);
    List<Supplier> findByOrganizationIdAndActiveTrueOrderByNameAsc(Long organizationId);
}
