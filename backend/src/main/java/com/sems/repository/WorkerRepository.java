package com.sems.repository;

import com.sems.entity.Worker;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface WorkerRepository extends JpaRepository<Worker, Long> {
    List<Worker> findByBranchId(Long branchId);
    List<Worker> findByBranchIdIn(Collection<Long> branchIds);
    Optional<Worker> findByUserId(Long userId);
    Optional<Worker> findByEmployeeId(String employeeId);
    Optional<Worker> findByBranchIdAndEmployeeId(Long branchId, String employeeId);
    Optional<Worker> findByBranchBranchCodeAndEmployeeId(String branchCode, String employeeId);
    Optional<Worker> findByBranchBranchCodeAndUserUsername(String branchCode, String username);
    List<Worker> findByBranchIdAndStatus(Long branchId, Worker.WorkerStatus status);
}
