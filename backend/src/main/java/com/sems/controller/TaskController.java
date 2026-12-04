package com.sems.controller;

import com.sems.entity.Task;
import com.sems.entity.TaskStatusHistory;
import com.sems.service.TaskService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/tasks")
public class TaskController {

    private final TaskService taskService;

    public TaskController(TaskService taskService) {
        this.taskService = taskService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'WORKER')")
    public ResponseEntity<List<Task>> getVisibleTasks() {
        return ResponseEntity.ok(taskService.getVisibleTasks());
    }

    @GetMapping("/branch/{branchId}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<List<Task>> getTasksByBranch(@PathVariable Long branchId) {
        return ResponseEntity.ok(taskService.getTasksByBranch(branchId));
    }

    @GetMapping("/worker/{workerId}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'WORKER')")
    public ResponseEntity<List<Task>> getTasksByWorker(@PathVariable Long workerId) {
        return ResponseEntity.ok(taskService.getTasksByWorker(workerId));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'WORKER')")
    public ResponseEntity<Task> getTaskById(@PathVariable Long id) {
        return ResponseEntity.ok(taskService.getTaskById(id));
    }

    @GetMapping("/{id}/history")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'WORKER')")
    public ResponseEntity<List<TaskStatusHistory>> getHistory(@PathVariable Long id) {
        return ResponseEntity.ok(taskService.getHistory(id));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Task> createTask(@RequestBody Map<String, Object> taskData) {
        Task task = new Task();
        task.setTitle((String) taskData.get("title"));
        task.setDescription((String) taskData.get("description"));
        if (taskData.get("priority") != null) {
            task.setPriority(Task.Priority.valueOf(taskData.get("priority").toString().toUpperCase()));
        }
        if (taskData.get("status") != null) {
            task.setStatus(Task.TaskStatus.valueOf(taskData.get("status").toString().toUpperCase()));
        }
        if (taskData.get("dueDate") != null && !taskData.get("dueDate").toString().isBlank()) {
            task.setDueDate(LocalDate.parse(taskData.get("dueDate").toString()));
        }
        if (taskData.get("branchId") == null) {
            throw new IllegalArgumentException("branchId is required");
        }

        Long branchId = Long.valueOf(taskData.get("branchId").toString());
        Long assignedToId = taskData.get("assignedToId") != null && !taskData.get("assignedToId").toString().isBlank()
                ? Long.valueOf(taskData.get("assignedToId").toString()) : null;

        return ResponseEntity.ok(taskService.createTask(task, branchId, assignedToId));
    }

    @PostMapping("/{id}/accept")
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN', 'OWNER')")
    public ResponseEntity<Task> acceptTask(@PathVariable Long id) {
        return ResponseEntity.ok(taskService.acceptTask(id));
    }

    @PostMapping("/{id}/progress")
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN', 'OWNER')")
    public ResponseEntity<Task> updateProgress(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Integer progress = body.get("progress") != null ? Integer.valueOf(body.get("progress").toString()) : null;
        String note = body.get("note") != null ? body.get("note").toString() : null;
        return ResponseEntity.ok(taskService.updateProgress(id, progress, note));
    }

    @PostMapping("/{id}/complete")
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN', 'OWNER')")
    public ResponseEntity<Task> completeTask(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        String notes = body != null && body.get("completionNotes") != null
                ? body.get("completionNotes").toString() : null;
        return ResponseEntity.ok(taskService.completeTask(id, notes));
    }

    @PutMapping("/{id}/assign")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Task> reassignTask(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        if (body.get("workerId") == null) {
            throw new IllegalArgumentException("workerId is required");
        }
        return ResponseEntity.ok(taskService.reassignTask(id, Long.valueOf(body.get("workerId").toString())));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'WORKER')")
    public ResponseEntity<Task> updateTask(@PathVariable Long id, @RequestBody Task task) {
        return ResponseEntity.ok(taskService.updateTask(id, task));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Void> deleteTask(@PathVariable Long id) {
        taskService.deleteTask(id);
        return ResponseEntity.ok().build();
    }

    /** Triggers the overdue sweep for the caller's own branches only. */
    @PostMapping("/enforce-overdue")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Map<String, Object>> enforceOverdue() {
        int updated = taskService.markOverdueTasks();
        return ResponseEntity.ok(Map.of("updated", updated));
    }
}
