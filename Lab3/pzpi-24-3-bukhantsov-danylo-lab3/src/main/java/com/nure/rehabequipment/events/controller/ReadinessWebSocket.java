package com.nure.rehabequipment.events.controller;

import com.nure.rehabequipment.access.service.SecurityConfig;
import com.nure.rehabequipment.access.service.SessionService;
import com.nure.rehabequipment.events.service.ReadinessMonitor;
import com.nure.rehabequipment.events.service.ReadinessMonitor.Frame;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.socket.*;
import org.springframework.web.socket.config.annotation.*;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Configuration
@EnableScheduling
@EnableWebSocket
public class ReadinessWebSocket extends TextWebSocketHandler
        implements WebSocketConfigurer, SubProtocolCapable {
    private final ReadinessMonitor monitor;
    private final SessionService sessions;
    private final JsonMapper json;
    private final Map<String, WebSocketSession> subscribers = new ConcurrentHashMap<>();

    public ReadinessWebSocket(ReadinessMonitor monitor, SessionService sessions, JsonMapper json) {
        this.monitor = monitor;
        this.sessions = sessions;
        this.json = json;
    }

    @Override
    public List<String> getSubProtocols() {
        return List.of("rehab.readiness.v1");
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(this, "/ws/readiness").addInterceptors(new HandshakeInterceptor() {
            @Override
            public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                    WebSocketHandler handler, Map<String, Object> attributes) {
                var headers = request.getHeaders();
                String bearer = SecurityConfig.readinessBearer(headers.getFirst("Authorization"),
                        headers.getFirst("Sec-WebSocket-Protocol"));
                if (bearer == null) return false;
                attributes.put("bearer", bearer);
                return true;
            }

            @Override
            public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                    WebSocketHandler handler, Exception exception) {}
        });
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws IOException {
        var connection = new ConcurrentWebSocketSessionDecorator(session, 3000, 128 * 1024);
        synchronized (connection) {
            subscribers.put(connection.getId(), connection);
            connection.sendMessage(new TextMessage(json.writeValueAsString(monitor.current())));
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws IOException {
        session.close(CloseStatus.POLICY_VIOLATION);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        subscribers.remove(session.getId());
    }

    @EventListener
    public void broadcast(Frame frame) {
        if (subscribers.isEmpty()) return;
        var message = new TextMessage(json.writeValueAsString(frame));
        subscribers.values().forEach(connection -> {
            try {
                var token = (String) connection.getAttributes().get("bearer");
                var actor = sessions.authenticate(token, false);
                if (actor.isEmpty() || !actor.get().permissions().contains("inventory.read"))
                    connection.close(CloseStatus.POLICY_VIOLATION);
                else synchronized (connection) {
                    if (connection.isOpen()) connection.sendMessage(message);
                }
            } catch (IOException | RuntimeException disconnected) {
                subscribers.remove(connection.getId());
                try {
                    connection.close(CloseStatus.SERVER_ERROR);
                } catch (IOException closeFailed) {
                    disconnected.addSuppressed(closeFailed);
                }
            }
        });
    }
}
