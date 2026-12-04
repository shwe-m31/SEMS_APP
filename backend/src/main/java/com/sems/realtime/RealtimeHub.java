package com.sems.realtime;

import com.sems.security.JwtTokenProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.net.URI;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Minimal, dependency-free realtime channel.
 *
 * Clients connect to /ws?token=<jwt>. The JWT is validated before the session is
 * registered and every message is addressed to an authenticated user id, so a
 * client cannot subscribe to another tenant's events. Database state remains the
 * source of truth; messages are only hints that fresh data is available.
 */
@Component
public class RealtimeHub extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(RealtimeHub.class);

    private final JwtTokenProvider tokenProvider;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Map<Long, Set<WebSocketSession>> sessionsByUser = new ConcurrentHashMap<>();

    public RealtimeHub(JwtTokenProvider tokenProvider) {
        this.tokenProvider = tokenProvider;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        Long userId = resolveUserId(session);
        if (userId == null) {
            session.close(CloseStatus.NOT_ACCEPTABLE.withReason("Invalid or missing token"));
            return;
        }
        session.getAttributes().put("userId", userId);
        sessionsByUser.computeIfAbsent(userId, key -> ConcurrentHashMap.newKeySet()).add(session);
        sendRaw(session, Map.of("event", "CONNECTED", "userId", userId, "timestamp", Instant.now().toString()));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Object userId = session.getAttributes().get("userId");
        if (userId instanceof Long id) {
            Set<WebSocketSession> sessions = sessionsByUser.get(id);
            if (sessions != null) {
                sessions.remove(session);
                if (sessions.isEmpty()) {
                    sessionsByUser.remove(id);
                }
            }
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        // Clients may send a lightweight heartbeat. No client payload mutates state.
        if ("PING".equalsIgnoreCase(message.getPayload())) {
            sendRaw(session, Map.of("event", "PONG", "timestamp", Instant.now().toString()));
        }
    }

    private Long resolveUserId(WebSocketSession session) {
        URI uri = session.getUri();
        if (uri == null || uri.getQuery() == null) {
            return null;
        }
        for (String part : uri.getQuery().split("&")) {
            if (part.startsWith("token=")) {
                String token = part.substring("token=".length());
                try {
                    if (tokenProvider.validateToken(token)) {
                        return tokenProvider.getUserIdFromToken(token);
                    }
                } catch (Exception ex) {
                    log.debug("Rejected websocket token: {}", ex.getMessage());
                }
            }
        }
        return null;
    }

    public void publishToUser(Long userId, String event, Map<String, Object> payload) {
        if (userId == null) return;
        Set<WebSocketSession> sessions = sessionsByUser.get(userId);
        if (sessions == null || sessions.isEmpty()) return;

        Map<String, Object> message = new java.util.HashMap<>();
        message.put("event", event);
        message.put("timestamp", Instant.now().toString());
        if (payload != null) message.putAll(payload);

        sessions.forEach(session -> sendRaw(session, message));
    }

    public void publishToUsers(Collection<Long> userIds, String event, Map<String, Object> payload) {
        if (userIds == null) return;
        userIds.stream().distinct().forEach(id -> publishToUser(id, event, payload));
    }

    private void sendRaw(WebSocketSession session, Map<String, Object> message) {
        try {
            if (session.isOpen()) {
                synchronized (session) {
                    session.sendMessage(new TextMessage(objectMapper.writeValueAsString(message)));
                }
            }
        } catch (Exception ex) {
            log.debug("Failed to push realtime event: {}", ex.getMessage());
        }
    }
}
