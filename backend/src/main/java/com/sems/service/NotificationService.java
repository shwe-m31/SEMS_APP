package com.sems.service;

import com.sems.entity.Branch;
import com.sems.entity.Notification;
import com.sems.entity.User;
import com.sems.realtime.RealtimeHub;
import com.sems.repository.BranchRepository;
import com.sems.repository.NotificationRepository;
import com.sems.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final BranchRepository branchRepository;
    private final RealtimeHub realtimeHub;

    public NotificationService(NotificationRepository notificationRepository,
                               UserRepository userRepository,
                               BranchRepository branchRepository,
                               RealtimeHub realtimeHub) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
        this.branchRepository = branchRepository;
        this.realtimeHub = realtimeHub;
    }

    @Transactional
    public Notification createNotification(Long userId, Long branchId,
                                           Notification.NotificationType type,
                                           String title, String message) {
        User user = userRepository.findById(userId).orElse(null);
        if (user == null) return null;

        Notification notification = new Notification();
        notification.setUser(user);
        if (branchId != null) {
            branchRepository.findById(branchId).ifPresent(notification::setBranch);
        }
        notification.setType(type);
        notification.setTitle(title);
        notification.setMessage(message);
        notification.setIsRead(false);

        Notification saved = notificationRepository.save(notification);

        Map<String, Object> payload = new HashMap<>();
        payload.put("notificationId", saved.getId());
        payload.put("type", saved.getType() != null ? saved.getType().name() : "OTHER");
        payload.put("title", saved.getTitle());
        payload.put("message", saved.getMessage());
        payload.put("branchId", branchId);
        realtimeHub.publishToUser(userId, "NOTIFICATION", payload);

        return saved;
    }

    public List<Notification> getNotificationsForUser(Long userId) {
        return notificationRepository.findByUserIdOrderByCreatedAtDesc(userId);
    }

    public long getUnreadCount(Long userId) {
        return notificationRepository.findByUserIdAndIsReadFalse(userId).size();
    }

    @Transactional
    public Notification markAsRead(Long id) {
        Notification notification = notificationRepository.findById(id).orElse(null);
        if (notification == null) return null;
        notification.setIsRead(true);
        return notificationRepository.save(notification);
    }

    /** Only the addressed user may mark a notification read. */
    @Transactional
    public Notification markAsReadForUser(Long id, Long userId) {
        Notification notification = notificationRepository.findById(id).orElse(null);
        if (notification == null || notification.getUser() == null
                || !notification.getUser().getId().equals(userId)) {
            return null;
        }
        notification.setIsRead(true);
        return notificationRepository.save(notification);
    }

    @Transactional
    public void markAllRead(Long userId) {
        List<Notification> unread = notificationRepository.findByUserIdAndIsReadFalse(userId);
        unread.forEach(n -> n.setIsRead(true));
        notificationRepository.saveAll(unread);
    }
}
