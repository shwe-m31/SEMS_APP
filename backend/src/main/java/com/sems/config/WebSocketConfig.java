package com.sems.config;

import com.sems.realtime.RealtimeHub;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final RealtimeHub realtimeHub;

    public WebSocketConfig(RealtimeHub realtimeHub) {
        this.realtimeHub = realtimeHub;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(realtimeHub, "/ws")
                .setAllowedOriginPatterns("*");
    }
}
