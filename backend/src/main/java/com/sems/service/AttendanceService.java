package com.sems.service;

import com.sems.entity.Attendance;
import com.sems.entity.Branch;
import com.sems.entity.Notification;
import com.sems.entity.Shift;
import com.sems.entity.Worker;
import com.sems.entity.WorkerShift;
import com.sems.realtime.RealtimeHub;
import com.sems.repository.AdminRepository;
import com.sems.repository.AttendanceRepository;
import com.sems.repository.ShiftRepository;
import com.sems.repository.WorkerRepository;
import com.sems.repository.WorkerShiftRepository;
import com.sems.security.AccessControlService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class AttendanceService {

    private static final LocalTime DEFAULT_SHIFT_START = LocalTime.of(9, 0);
    private static final int LATE_GRACE_MINUTES = 10;

    private final AttendanceRepository attendanceRepository;
    private final WorkerRepository workerRepository;
    private final WorkerShiftRepository workerShiftRepository;
    private final ShiftRepository shiftRepository;
    private final AdminRepository adminRepository;
    private final AccessControlService accessControl;
    private final NotificationService notificationService;
    private final RealtimeHub realtimeHub;

    public AttendanceService(AttendanceRepository attendanceRepository,
                             WorkerRepository workerRepository,
                             WorkerShiftRepository workerShiftRepository,
                             ShiftRepository shiftRepository,
                             AdminRepository adminRepository,
                             AccessControlService accessControl,
                             NotificationService notificationService,
                             RealtimeHub realtimeHub) {
        this.attendanceRepository = attendanceRepository;
        this.workerRepository = workerRepository;
        this.workerShiftRepository = workerShiftRepository;
        this.shiftRepository = shiftRepository;
        this.adminRepository = adminRepository;
        this.accessControl = accessControl;
        this.notificationService = notificationService;
        this.realtimeHub = realtimeHub;
    }

    public List<Attendance> getAttendanceByWorker(Long workerId) {
        accessControl.checkWorker(workerId);
        return attendanceRepository.findByWorkerId(workerId);
    }

    public List<Attendance> getAttendanceByBranchAndDate(Long branchId, LocalDate date) {
        accessControl.checkBranch(branchId);
        return attendanceRepository.findByBranchIdAndDate(branchId, date);
    }

    public List<Attendance> getAttendanceByBranchRange(Long branchId, LocalDate start, LocalDate end) {
        accessControl.checkBranch(branchId);
        return attendanceRepository.findByBranchIdAndDateBetween(branchId, start, end);
    }

    public Optional<Attendance> getAttendanceByWorkerAndDate(Long workerId, LocalDate date) {
        accessControl.checkWorker(workerId);
        return attendanceRepository.findByWorkerIdAndDate(workerId, date);
    }

    /** Worker self check-in. Repeated calls never create duplicate rows. */
    @Transactional
    public Map<String, Object> checkIn() {
        AccessControlService.Actor actor = accessControl.current();
        if (actor.worker() == null) {
            throw new AccessDeniedException("Only workers can check in through this endpoint");
        }
        Worker worker = actor.worker();
        Branch branch = worker.getBranch();
        LocalDate today = LocalDate.now();

        Attendance attendance = attendanceRepository.findByWorkerIdAndDate(worker.getId(), today).orElse(null);
        if (attendance != null && attendance.getCheckInTime() != null) {
            throw new IllegalStateException("You have already checked in today at " + attendance.getCheckInTime());
        }

        LocalTime now = LocalTime.now();
        LocalTime shiftStart = resolveShiftStart(worker.getId(), today);
        boolean late = now.isAfter(shiftStart.plusMinutes(LATE_GRACE_MINUTES));

        if (attendance == null) {
            attendance = new Attendance();
            attendance.setWorker(worker);
            attendance.setBranch(branch);
            attendance.setDate(today);
        }
        attendance.setCheckInTime(now);
        attendance.setStatus(late ? Attendance.AttendanceStatus.LATE : Attendance.AttendanceStatus.PRESENT);
        Attendance saved = attendanceRepository.save(attendance);

        if (late) {
            adminRepository.findByBranchId(branch.getId()).forEach(admin ->
                    notificationService.createNotification(admin.getUser().getId(), branch.getId(),
                            Notification.NotificationType.ATTENDANCE_ISSUE,
                            "Late check-in",
                            worker.getUser().getName() + " checked in at " + now + " (shift starts " + shiftStart + ")"));
        }

        Map<String, Object> payload = new HashMap<>();
        payload.put("workerId", worker.getId());
        payload.put("workerName", worker.getUser().getName());
        payload.put("date", today.toString());
        payload.put("status", saved.getStatus().name());
        payload.put("checkInTime", now.toString());
        payload.put("branchId", branch.getId());
        realtimeHub.publishToUsers(notificationRecipients(branch), "ATTENDANCE_UPDATED", payload);

        return attendanceView(saved);
    }

    /** Worker self check-out, idempotent for the same timestamp. */
    @Transactional
    public Map<String, Object> checkOut() {
        AccessControlService.Actor actor = accessControl.current();
        if (actor.worker() == null) {
            throw new AccessDeniedException("Only workers can check out through this endpoint");
        }
        Worker worker = actor.worker();
        LocalDate today = LocalDate.now();
        Attendance attendance = attendanceRepository.findByWorkerIdAndDate(worker.getId(), today)
                .orElseThrow(() -> new IllegalStateException("You must check in before checking out"));
        if (attendance.getCheckInTime() == null) {
            throw new IllegalStateException("You must check in before checking out");
        }

        LocalTime now = LocalTime.now();
        attendance.setCheckOutTime(now);
        if (attendance.getStatus() != Attendance.AttendanceStatus.HALF_DAY) {
            long minutes = Duration.between(attendance.getCheckInTime(), now).toMinutes();
            if (minutes > 0 && minutes < 240) {
                attendance.setStatus(Attendance.AttendanceStatus.HALF_DAY);
            }
        }
        Attendance saved = attendanceRepository.save(attendance);

        Map<String, Object> payload = new HashMap<>();
        payload.put("workerId", worker.getId());
        payload.put("workerName", worker.getUser().getName());
        payload.put("date", today.toString());
        payload.put("status", saved.getStatus().name());
        payload.put("checkOutTime", now.toString());
        payload.put("branchId", worker.getBranch().getId());
        realtimeHub.publishToUsers(notificationRecipients(worker.getBranch()), "ATTENDANCE_UPDATED", payload);

        return attendanceView(saved);
    }

    /** Admin recording attendance for a worker (also used by older clients). */
    @Transactional
    public Attendance markAttendance(Long workerId, Long branchId, LocalTime checkInTime,
                                     Attendance.AttendanceStatus status) {
        Worker worker = accessControl.checkWorker(workerId);
        Branch branch = accessControl.checkBranch(branchId);
        if (!worker.getBranch().getId().equals(branch.getId())) {
            throw new IllegalArgumentException("Worker does not belong to the selected branch");
        }
        AccessControlService.Actor actor = accessControl.current();
        if (actor.isWorker() && !worker.getId().equals(actor.worker().getId())) {
            throw new AccessDeniedException("Workers cannot mark attendance for other workers");
        }

        LocalDate today = LocalDate.now();
        Attendance attendance = attendanceRepository.findByWorkerIdAndDate(workerId, today).orElse(null);
        if (attendance == null) {
            attendance = new Attendance();
            attendance.setWorker(worker);
            attendance.setBranch(branch);
            attendance.setDate(today);
        }
        attendance.setCheckInTime(checkInTime);
        if (status != null) {
            attendance.setStatus(status);
        } else if (attendance.getStatus() == null) {
            attendance.setStatus(Attendance.AttendanceStatus.PRESENT);
        }
        Attendance saved = attendanceRepository.save(attendance);
        return saved;
    }

    @Transactional
    public Attendance updateAttendance(Long id, LocalTime checkOutTime, Attendance.AttendanceStatus status) {
        Attendance attendance = attendanceRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Attendance record not found"));
        accessControl.checkBranch(attendance.getBranch().getId());
        if (accessControl.current().isWorker()) {
            throw new AccessDeniedException("Workers cannot edit attendance records directly");
        }
        if (checkOutTime != null) {
            attendance.setCheckOutTime(checkOutTime);
        }
        if (status != null) {
            attendance.setStatus(status);
        }
        return attendanceRepository.save(attendance);
    }

    public Map<String, Object> attendanceView(Attendance attendance) {
        Map<String, Object> view = new HashMap<>();
        view.put("id", attendance.getId());
        view.put("date", attendance.getDate());
        view.put("status", attendance.getStatus());
        view.put("checkInTime", attendance.getCheckInTime());
        view.put("checkOutTime", attendance.getCheckOutTime());
        view.put("workingMinutes", workingMinutes(attendance));
        view.put("workerId", attendance.getWorker() != null ? attendance.getWorker().getId() : null);
        return view;
    }

    public long workingMinutes(Attendance attendance) {
        if (attendance.getCheckInTime() == null || attendance.getCheckOutTime() == null) {
            return 0;
        }
        return Math.max(0, Duration.between(attendance.getCheckInTime(), attendance.getCheckOutTime()).toMinutes());
    }

    private LocalTime resolveShiftStart(Long workerId, LocalDate date) {
        List<WorkerShift> assignments = workerShiftRepository.findByWorkerIdAndDate(workerId, date);
        if (!assignments.isEmpty()) {
            Shift shift = assignments.get(0).getShift();
            if (shift != null && shift.getStartTime() != null) {
                return shift.getStartTime();
            }
        }
        return DEFAULT_SHIFT_START;
    }

    private List<Long> notificationRecipients(Branch branch) {
        List<Long> ids = new java.util.ArrayList<>();
        adminRepository.findByBranchId(branch.getId()).forEach(a -> ids.add(a.getUser().getId()));
        if (branch.getOrganization() != null && branch.getOrganization().getOwner() != null) {
            ids.add(branch.getOrganization().getOwner().getId());
        }
        return ids;
    }
}
