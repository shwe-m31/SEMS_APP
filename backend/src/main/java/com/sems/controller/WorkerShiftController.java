package com.sems.controller;

import com.sems.entity.Branch;
import com.sems.entity.Shift;
import com.sems.entity.Worker;
import com.sems.entity.WorkerShift;
import com.sems.repository.ShiftRepository;
import com.sems.repository.WorkerRepository;
import com.sems.repository.WorkerShiftRepository;
import com.sems.security.AccessControlService;
import com.sems.service.WorkerShiftService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/worker-shifts")
public class WorkerShiftController {

    private final WorkerShiftService workerShiftService;
    private final AccessControlService accessControl;
    private final WorkerRepository workerRepository;
    private final ShiftRepository shiftRepository;
    private final WorkerShiftRepository workerShiftRepository;

    public WorkerShiftController(WorkerShiftService workerShiftService,
                                 AccessControlService accessControl,
                                 WorkerRepository workerRepository,
                                 ShiftRepository shiftRepository,
                                 WorkerShiftRepository workerShiftRepository) {
        this.workerShiftService = workerShiftService;
        this.accessControl = accessControl;
        this.workerRepository = workerRepository;
        this.shiftRepository = shiftRepository;
        this.workerShiftRepository = workerShiftRepository;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'WORKER')")
    public ResponseEntity<List<WorkerShift>> getAllWorkerShifts() {
        AccessControlService.Actor actor = accessControl.current();
        Set<Long> branchIds = accessControl.accessibleBranches().stream()
                .map(Branch::getId).collect(Collectors.toSet());
        List<WorkerShift> shifts = workerShiftService.getAllWorkerShifts().stream()
                .filter(ws -> ws.getWorker() != null && ws.getWorker().getBranch() != null
                        && branchIds.contains(ws.getWorker().getBranch().getId()))
                .filter(ws -> !actor.isWorker() || ws.getWorker().getId().equals(actor.worker().getId()))
                .toList();
        return ResponseEntity.ok(shifts);
    }

    @GetMapping("/worker/{workerId}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'WORKER')")
    public ResponseEntity<List<WorkerShift>> getWorkerShiftsByWorker(@PathVariable Long workerId) {
        accessControl.checkWorker(workerId);
        return ResponseEntity.ok(workerShiftService.getWorkerShiftsByWorker(workerId));
    }

    @GetMapping("/shift/{shiftId}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'WORKER')")
    public ResponseEntity<List<WorkerShift>> getWorkerShiftsByShift(@PathVariable Long shiftId) {
        Shift shift = shiftRepository.findById(shiftId)
                .orElseThrow(() -> new IllegalArgumentException("Shift not found"));
        accessControl.checkBranch(shift.getBranch().getId());
        List<WorkerShift> assignments = workerShiftService.getWorkerShiftsByShift(shiftId);
        AccessControlService.Actor actor = accessControl.current();
        if (actor.isWorker()) {
            assignments = assignments.stream()
                    .filter(ws -> ws.getWorker() != null && ws.getWorker().getId().equals(actor.worker().getId()))
                    .toList();
        }
        return ResponseEntity.ok(assignments);
    }

    @GetMapping("/date/{date}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'WORKER')")
    public ResponseEntity<List<WorkerShift>> getWorkerShiftsByDate(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        AccessControlService.Actor actor = accessControl.current();
        Set<Long> branchIds = accessControl.accessibleBranches().stream()
                .map(Branch::getId).collect(Collectors.toSet());
        List<WorkerShift> shifts = workerShiftService.getWorkerShiftsByDate(date).stream()
                .filter(ws -> ws.getWorker() != null && ws.getWorker().getBranch() != null
                        && branchIds.contains(ws.getWorker().getBranch().getId()))
                .filter(ws -> !actor.isWorker() || ws.getWorker().getId().equals(actor.worker().getId()))
                .toList();
        return ResponseEntity.ok(shifts);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<WorkerShift> assignShiftToWorker(@RequestBody Map<String, Object> assignmentData) {
        if (assignmentData.get("workerId") == null || assignmentData.get("shiftId") == null
                || assignmentData.get("date") == null) {
            throw new IllegalArgumentException("workerId, shiftId and date are required");
        }
        Long workerId = Long.valueOf(assignmentData.get("workerId").toString());
        Long shiftId = Long.valueOf(assignmentData.get("shiftId").toString());
        LocalDate date = LocalDate.parse(assignmentData.get("date").toString());

        Worker worker = accessControl.checkWorker(workerId);
        Shift shift = shiftRepository.findById(shiftId)
                .orElseThrow(() -> new IllegalArgumentException("Shift not found"));
        if (!shift.getBranch().getId().equals(worker.getBranch().getId())) {
            throw new IllegalArgumentException("Worker and shift must belong to the same branch");
        }
        accessControl.checkBranch(shift.getBranch().getId());

        // Conflict validation: no two shifts for the same worker/date, and no overlapping times.
        List<WorkerShift> existing = workerShiftRepository.findByWorkerIdAndDate(workerId, date);
        for (WorkerShift current : existing) {
            if (current.getShift() == null) continue;
            if (current.getShift().getId().equals(shiftId)) {
                throw new IllegalStateException("This worker is already assigned to that shift on " + date);
            }
            boolean overlaps = shift.getStartTime().isBefore(current.getShift().getEndTime())
                    && current.getShift().getStartTime().isBefore(shift.getEndTime());
            if (overlaps) {
                throw new IllegalStateException("Shift overlaps with " + current.getShift().getName()
                        + " already assigned on " + date);
            }
        }

        WorkerShift workerShift = workerShiftService.assignShiftToWorker(workerId, shiftId, date);
        return ResponseEntity.ok(workerShift);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Void> deleteWorkerShift(@PathVariable Long id) {
        WorkerShift assignment = workerShiftRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Shift assignment not found"));
        if (assignment.getWorker() != null) {
            accessControl.checkBranch(assignment.getWorker().getBranch().getId());
        }
        workerShiftService.deleteWorkerShift(id);
        return ResponseEntity.ok().build();
    }
}
