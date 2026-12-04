package com.sems.service;

import com.sems.entity.Admin;
import com.sems.entity.Branch;
import com.sems.entity.Notification;
import com.sems.entity.Task;
import com.sems.entity.TaskStatusHistory;
import com.sems.entity.Worker;
import com.sems.realtime.RealtimeHub;
import com.sems.repository.AdminRepository;
import com.sems.repository.BranchRepository;
import com.sems.repository.TaskRepository;
import com.sems.repository.TaskStatusHistoryRepository;
import com.sems.repository.WorkerRepository;
import com.sems.security.AccessControlService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class TaskService {

    private final TaskRepository taskRepository;
    private final WorkerRepository workerRepository;
    private final AdminRepository adminRepository;
    private final BranchRepository branchRepository;
    private final TaskStatusHistoryRepository historyRepository;
    private final NotificationService notificationService;
    private final AccessControlService accessControl;
    private final RealtimeHub realtimeHub;

    public TaskService(TaskRepository taskRepository,
                       WorkerRepository workerRepository,
                       AdminRepository adminRepository,
                       BranchRepository branchRepository,
                       TaskStatusHistoryRepository historyRepository,
                       NotificationService notificationService,
                       AccessControlService accessControl,
                       RealtimeHub realtimeHub) {
        this.taskRepository = taskRepository;
        this.workerRepository = workerRepository;
        this.adminRepository = adminRepository;
        this.branchRepository = branchRepository;
        this.historyRepository = historyRepository;
        this.notificationService = notificationService;
        this.accessControl = accessControl;
        this.realtimeHub = realtimeHub;
    }

    /** Everything the caller may see: a worker's own tasks, or all branches in their scope. */
    public List<Task> getVisibleTasks() {
        AccessControlService.Actor actor = accessControl.current();
        if (actor.isWorker()) {
            if (actor.worker() == null) return List.of();
            return taskRepository.findByAssignedToId(actor.worker().getId());
        }
        List<Long> branchIds = accessControl.accessibleBranches().stream().map(Branch::getId).toList();
        if (branchIds.isEmpty()) return List.of();
        markOverdueTasksForBranches(branchIds);
        return taskRepository.findByBranchIdIn(branchIds);
    }

    public List<Task> getTasksByBranch(Long branchId) {
        accessControl.checkBranch(branchId);
        markOverdueTasksForBranches(List.of(branchId));
        return taskRepository.findByBranchId(branchId);
    }

    /** Marks only the given branches' past-due tasks OVERDUE (used by dashboards and lists). */
    @Transactional
    public int markOverdueTasksForBranches(Collection<Long> branchIds) {
        if (branchIds == null || branchIds.isEmpty()) return 0;
        return flagOverdue(taskRepository.findByBranchIdIn(branchIds).stream().filter(this::isPastDue).toList());
    }

    /** Sweep restricted to the caller's own branches; used by the manual endpoint. */
    @Transactional
    public int markOverdueTasks() {
        return markOverdueTasksForBranches(
                accessControl.accessibleBranches().stream().map(Branch::getId).toList());
    }

    public List<Task> getTasksByWorker(Long workerId) {
        accessControl.checkWorker(workerId);
        return taskRepository.findByAssignedToId(workerId);
    }

    public Task getTaskById(Long id) {
        Task task = requireTask(id);
        accessControl.checkBranch(task.getBranch().getId());
        AccessControlService.Actor actor = accessControl.current();
        if (actor.isWorker()
                && (task.getAssignedTo() == null || !task.getAssignedTo().getId().equals(actor.worker().getId()))) {
            throw new AccessDeniedException("Workers can only view their own tasks");
        }
        return task;
    }

    public List<TaskStatusHistory> getHistory(Long taskId) {
        getTaskById(taskId);
        return historyRepository.findByTaskIdOrderByCreatedAtAsc(taskId);
    }

    @Transactional
    public Task createTask(Task task, Long branchId, Long assignedToId) {
        AccessControlService.Actor actor = accessControl.current();
        if (actor.isWorker()) {
            throw new AccessDeniedException("Workers cannot create tasks");
        }
        Branch branch = accessControl.checkBranch(branchId);

        Admin creator = actor.admin();
        if (creator == null) {
            creator = adminRepository.findFirstByBranchId(branchId).orElse(null);
        }
        if (creator == null) {
            throw new IllegalStateException("No branch administrator exists to own this task");
        }

        Worker assignedTo = null;
        if (assignedToId != null) {
            assignedTo = workerRepository.findById(assignedToId)
                    .orElseThrow(() -> new IllegalArgumentException("Assigned worker not found"));
            if (!assignedTo.getBranch().getId().equals(branchId)) {
                throw new IllegalArgumentException("Assigned worker must belong to the same branch");
            }
            if (assignedTo.getStatus() != Worker.WorkerStatus.ACTIVE) {
                throw new IllegalArgumentException("Cannot assign work to an inactive worker");
            }
        }

        if (task.getTitle() == null || task.getTitle().trim().isEmpty()) {
            throw new IllegalArgumentException("Task title is required");
        }
        task.setBranch(branch);
        task.setAssignedTo(assignedTo);
        task.setAssignedBy(creator);
        if (task.getStatus() == null) {
            task.setStatus(Task.TaskStatus.PENDING);
        }
        if (task.getPriority() == null) {
            task.setPriority(Task.Priority.MEDIUM);
        }
        if (task.getProgress() == null) {
            task.setProgress(0);
        }

        Task saved = taskRepository.save(task);
        recordHistory(saved, null, saved.getStatus(), actor.userId(), "Task created");

        if (assignedTo != null) {
            notify(assignedTo.getUser().getId(), branch, Notification.NotificationType.NEW_TASK,
                    "New task assigned",
                    "You have been assigned: " + saved.getTitle()
                            + (saved.getDueDate() != null ? " (due " + saved.getDueDate() + ")" : ""));
            publishTaskEvent("TASK_ASSIGNED", saved, assignedTo.getUser().getId());
        }
        publishTaskEvent("TASK_CREATED", saved, null);
        return saved;
    }

    /** Worker accepts / starts a task. Only the assignee may do so. */
    @Transactional
    public Task acceptTask(Long id) {
        Task task = requireTask(id);
        AccessControlService.Actor actor = accessControl.current();
        if (actor.isWorker()) {
            if (task.getAssignedTo() == null || !task.getAssignedTo().getId().equals(actor.worker().getId())) {
                throw new AccessDeniedException("Workers can only update their own tasks");
            }
        } else {
            accessControl.checkBranch(task.getBranch().getId());
        }

        Task.TaskStatus from = task.getStatus();
        if (from == Task.TaskStatus.COMPLETED) {
            throw new IllegalStateException("Completed tasks cannot be restarted");
        }
        task.setStatus(Task.TaskStatus.IN_PROGRESS);
        if (task.getStartedAt() == null) {
            task.setStartedAt(LocalDateTime.now());
        }
        if (task.getProgress() == null || task.getProgress() < 5) {
            task.setProgress(5);
        }
        Task saved = taskRepository.save(task);
        recordHistory(saved, from, saved.getStatus(), actor.userId(), "Task accepted/started");
        publishTaskEvent("TASK_UPDATED", saved, adminUserId(saved));
        return saved;
    }

    @Transactional
    public Task updateProgress(Long id, Integer progress, String note) {
        Task task = requireOwnedTask(id);
        AccessControlService.Actor actor = accessControl.current();
        Task.TaskStatus from = task.getStatus();

        int bounded = progress == null ? 0 : Math.max(0, Math.min(100, progress));
        task.setProgress(bounded);
        if (task.getStatus() == Task.TaskStatus.PENDING) {
            task.setStatus(Task.TaskStatus.IN_PROGRESS);
            task.setStartedAt(LocalDateTime.now());
        }
        Task saved = taskRepository.save(task);
        recordHistory(saved, from, saved.getStatus(), actor.userId(),
                note != null && !note.isBlank() ? note : "Progress updated to " + bounded + "%");
        publishTaskEvent("TASK_UPDATED", saved, adminUserId(saved));
        return saved;
    }

    @Transactional
    public Task completeTask(Long id, String completionNotes) {
        Task task = requireOwnedTask(id);
        AccessControlService.Actor actor = accessControl.current();
        Task.TaskStatus from = task.getStatus();

        task.setStatus(Task.TaskStatus.COMPLETED);
        task.setProgress(100);
        task.setCompletedAt(LocalDateTime.now());
        if (completionNotes != null && !completionNotes.isBlank()) {
            task.setCompletionNotes(completionNotes);
        }
        Task saved = taskRepository.save(task);
        recordHistory(saved, from, saved.getStatus(), actor.userId(),
                completionNotes != null && !completionNotes.isBlank() ? completionNotes : "Task completed");

        Long adminUserId = adminUserId(saved);
        if (adminUserId != null) {
            notify(adminUserId, saved.getBranch(), Notification.NotificationType.OTHER,
                    "Task completed: " + saved.getTitle(),
                    (saved.getAssignedTo() != null ? saved.getAssignedTo().getUser().getName() : "A worker")
                            + " completed the task.");
        }
        Long ownerUserId = ownerUserId(saved);
        if (ownerUserId != null) {
            notify(ownerUserId, saved.getBranch(), Notification.NotificationType.OTHER,
                    "Task completed", saved.getTitle() + " was completed at " + saved.getBranch().getName());
        }
        publishTaskEvent("TASK_COMPLETED", saved, adminUserId);
        return saved;
    }

    @Transactional
    public Task reassignTask(Long id, Long workerId) {
        Task task = requireTask(id);
        accessControl.checkBranch(task.getBranch().getId());
        if (accessControl.current().isWorker()) {
            throw new AccessDeniedException("Workers cannot reassign tasks");
        }
        Worker worker = workerRepository.findById(workerId)
                .orElseThrow(() -> new IllegalArgumentException("Worker not found"));
        if (!worker.getBranch().getId().equals(task.getBranch().getId())) {
            throw new IllegalArgumentException("Worker must belong to the task branch");
        }
        Worker previous = task.getAssignedTo();
        task.setAssignedTo(worker);
        if (task.getStatus() == Task.TaskStatus.COMPLETED) {
            task.setStatus(Task.TaskStatus.PENDING);
            task.setCompletedAt(null);
            task.setProgress(0);
        }
        Task saved = taskRepository.save(task);
        recordHistory(saved, null, saved.getStatus(), accessControl.currentUserId(),
                "Reassigned from " + (previous != null ? previous.getUser().getName() : "unassigned")
                        + " to " + worker.getUser().getName());
        notify(worker.getUser().getId(), saved.getBranch(), Notification.NotificationType.NEW_TASK,
                "Task reassigned to you", saved.getTitle());
        publishTaskEvent("TASK_ASSIGNED", saved, worker.getUser().getId());
        return saved;
    }

    @Transactional
    public Task updateTask(Long id, Task taskDetails) {
        Task task = requireTask(id);
        accessControl.checkBranch(task.getBranch().getId());
        AccessControlService.Actor actor = accessControl.current();
        Task.TaskStatus from = task.getStatus();

        if (actor.isWorker()) {
            if (task.getAssignedTo() == null || !task.getAssignedTo().getId().equals(actor.worker().getId())) {
                throw new AccessDeniedException("Workers can only update their own tasks");
            }
            // Workers may only move their own task forward; structural fields are immutable.
            if (taskDetails.getStatus() != null) {
                if (taskDetails.getStatus() != Task.TaskStatus.IN_PROGRESS
                        && taskDetails.getStatus() != Task.TaskStatus.COMPLETED) {
                    throw new AccessDeniedException("Workers may only start or complete tasks");
                }
                task.setStatus(taskDetails.getStatus());
                if (taskDetails.getStatus() == Task.TaskStatus.IN_PROGRESS && task.getStartedAt() == null) {
                    task.setStartedAt(LocalDateTime.now());
                }
                if (taskDetails.getStatus() == Task.TaskStatus.COMPLETED) {
                    task.setCompletedAt(LocalDateTime.now());
                    task.setProgress(100);
                }
            }
            if (taskDetails.getCompletionNotes() != null) {
                task.setCompletionNotes(taskDetails.getCompletionNotes());
            }
            if (taskDetails.getProgress() != null) {
                task.setProgress(Math.max(0, Math.min(100, taskDetails.getProgress())));
            }
        } else {
            if (taskDetails.getTitle() != null) task.setTitle(taskDetails.getTitle());
            if (taskDetails.getDescription() != null) task.setDescription(taskDetails.getDescription());
            if (taskDetails.getPriority() != null) task.setPriority(taskDetails.getPriority());
            if (taskDetails.getStatus() != null) {
                task.setStatus(taskDetails.getStatus());
                if (taskDetails.getStatus() == Task.TaskStatus.COMPLETED) {
                    task.setCompletedAt(LocalDateTime.now());
                    task.setProgress(100);
                }
            }
            if (taskDetails.getDueDate() != null) task.setDueDate(taskDetails.getDueDate());
            if (taskDetails.getProgress() != null) {
                task.setProgress(Math.max(0, Math.min(100, taskDetails.getProgress())));
            }
            if (taskDetails.getCompletionNotes() != null) {
                task.setCompletionNotes(taskDetails.getCompletionNotes());
            }
        }

        Task saved = taskRepository.save(task);
        if (from != saved.getStatus()) {
            recordHistory(saved, from, saved.getStatus(), actor.userId(), "Status updated");
        }
        publishTaskEvent("TASK_UPDATED", saved, adminUserId(saved));
        return saved;
    }

    @Transactional
    public void deleteTask(Long id) {
        Task task = requireTask(id);
        accessControl.checkBranch(task.getBranch().getId());
        if (accessControl.current().isWorker()) {
            throw new AccessDeniedException("Workers cannot delete tasks");
        }
        taskRepository.delete(task);
    }

    /**
     * Daily system-wide sweep. It intentionally spans every tenant because it is a
     * scheduled maintenance job, never a request made on behalf of one user.
     */
    @Scheduled(cron = "0 5 0 * * *")
    @Transactional
    public int enforceOverdueTasks() {
        return flagOverdue(taskRepository.findByDueDateBeforeAndStatusIn(
                LocalDate.now(), Arrays.asList(Task.TaskStatus.PENDING, Task.TaskStatus.IN_PROGRESS)));
    }

    private boolean isPastDue(Task task) {
        return task.getDueDate() != null && task.getDueDate().isBefore(LocalDate.now())
                && (task.getStatus() == Task.TaskStatus.PENDING
                || task.getStatus() == Task.TaskStatus.IN_PROGRESS);
    }

    /** Single place that flips tasks to OVERDUE, records history and alerts the assignee and admin. */
    private int flagOverdue(List<Task> candidates) {
        for (Task task : candidates) {
            Task.TaskStatus from = task.getStatus();
            task.setStatus(Task.TaskStatus.OVERDUE);
            taskRepository.save(task);
            recordHistory(task, from, Task.TaskStatus.OVERDUE, null, "Due date passed");

            if (task.getAssignedTo() != null) {
                notify(task.getAssignedTo().getUser().getId(), task.getBranch(),
                        Notification.NotificationType.TASK_OVERDUE,
                        "Task overdue", task.getTitle() + " was due on " + task.getDueDate());
            }
            Long adminUserId = adminUserId(task);
            if (adminUserId != null) {
                notify(adminUserId, task.getBranch(), Notification.NotificationType.TASK_OVERDUE,
                        "Task overdue: " + task.getTitle(),
                        "Assigned to " + (task.getAssignedTo() != null
                                ? task.getAssignedTo().getUser().getName() : "unassigned")
                                + ", due " + task.getDueDate());
            }
            publishTaskEvent("TASK_OVERDUE", task, adminUserId);
        }
        return candidates.size();
    }

    private Task requireTask(Long id) {
        return taskRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Task not found"));
    }

    /** Assignee (worker) or a manager scoped to the branch. */
    private Task requireOwnedTask(Long id) {
        Task task = requireTask(id);
        accessControl.checkBranch(task.getBranch().getId());
        AccessControlService.Actor actor = accessControl.current();
        if (actor.isWorker()) {
            if (task.getAssignedTo() == null || !task.getAssignedTo().getId().equals(actor.worker().getId())) {
                throw new AccessDeniedException("Workers can only update their own tasks");
            }
        }
        return task;
    }

    private void recordHistory(Task task, Task.TaskStatus from, Task.TaskStatus to, Long userId, String note) {
        TaskStatusHistory history = new TaskStatusHistory();
        history.setTask(task);
        history.setFromStatus(from);
        history.setToStatus(to);
        history.setChangedBy(userId);
        history.setNote(note);
        historyRepository.save(history);
    }

    private void notify(Long userId, Branch branch, Notification.NotificationType type,
                        String title, String message) {
        notificationService.createNotification(userId, branch != null ? branch.getId() : null, type, title, message);
    }

    private Long adminUserId(Task task) {
        if (task.getAssignedBy() != null && task.getAssignedBy().getUser() != null) {
            return task.getAssignedBy().getUser().getId();
        }
        return adminRepository.findFirstByBranchId(task.getBranch().getId())
                .map(a -> a.getUser().getId()).orElse(null);
    }

    private Long ownerUserId(Task task) {
        Branch branch = task.getBranch();
        if (branch != null && branch.getOrganization() != null && branch.getOrganization().getOwner() != null) {
            return branch.getOrganization().getOwner().getId();
        }
        return null;
    }

    private void publishTaskEvent(String event, Task task, Long extraUserId) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("taskId", task.getId());
        payload.put("title", task.getTitle());
        payload.put("status", task.getStatus() != null ? task.getStatus().name() : null);
        payload.put("priority", task.getPriority() != null ? task.getPriority().name() : null);
        payload.put("progress", task.getProgress());
        payload.put("branchId", task.getBranch() != null ? task.getBranch().getId() : null);
        payload.put("assignedToId", task.getAssignedTo() != null ? task.getAssignedTo().getId() : null);
        payload.put("assignedToName", task.getAssignedTo() != null ? task.getAssignedTo().getUser().getName() : null);

        List<Long> recipients = new ArrayList<>();
        if (task.getAssignedTo() != null) {
            recipients.add(task.getAssignedTo().getUser().getId());
        }
        Long adminUserId = adminUserId(task);
        if (adminUserId != null) recipients.add(adminUserId);
        Long ownerUserId = ownerUserId(task);
        if (ownerUserId != null) recipients.add(ownerUserId);
        if (extraUserId != null) recipients.add(extraUserId);

        realtimeHub.publishToUsers(recipients, event, payload);
    }
}
