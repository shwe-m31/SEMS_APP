package com.sems.repository;

import com.sems.entity.Task;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

@Repository
public interface TaskRepository extends JpaRepository<Task, Long> {
    List<Task> findByBranchId(Long branchId);
    List<Task> findByBranchIdIn(Collection<Long> branchIds);
    List<Task> findByAssignedToId(Long workerId);
    List<Task> findByBranchIdAndStatus(Long branchId, Task.TaskStatus status);
    List<Task> findByBranchIdInAndStatus(Collection<Long> branchIds, Task.TaskStatus status);
    List<Task> findByAssignedToIdAndStatus(Long workerId, Task.TaskStatus status);
    List<Task> findByAssignedToIdAndDueDateBeforeAndStatusIn(Long workerId, LocalDate dueDate, Collection<Task.TaskStatus> statuses);
    List<Task> findByDueDateBeforeAndStatusIn(LocalDate dueDate, Collection<Task.TaskStatus> statuses);
    List<Task> findByBranchIdInAndCreatedAtBetween(Collection<Long> branchIds, java.time.LocalDateTime from, java.time.LocalDateTime to);
}
