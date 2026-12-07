package com.aihealth.module.consult.ws;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.config.AppProperties;
import com.aihealth.module.consult.service.VoiceRateLimiter;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * 流式语音 WebSocket 透明转发代理：
 * 负责限流与并发 1 路槽位控制、通过 JDK 标准 WebSocket 桥接 ai-service，并提供 5s 握手/3s 首候选/15s 空闲/75s 硬上限保护
 *
 * @author xiaoqi
 * @date 2026-12-07
 */
@Slf4j
@Component
public class VoiceStreamProxyHandler extends AbstractWebSocketHandler implements DisposableBean {

    private static final int CONNECT_TIMEOUT_SECONDS = 5;
    private static final int FIRST_PARTIAL_TIMEOUT_SECONDS = 3;
    private static final int IDLE_TIMEOUT_SECONDS = 15;
    private static final int HARD_LIMIT_SECONDS = 75;
    private static final int SEND_TIME_LIMIT_MS = 5000;
    private static final int BUFFER_SIZE_LIMIT_BYTES = 512 * 1024;

    private final AppProperties appProperties;
    private final VoiceRateLimiter voiceRateLimiter;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final ScheduledExecutorService scheduler;
    private final Map<String, BridgeContext> bridges = new ConcurrentHashMap<>();

    public VoiceStreamProxyHandler(
            AppProperties appProperties,
            VoiceRateLimiter voiceRateLimiter,
            ObjectMapper objectMapper
    ) {
        this.appProperties = appProperties;
        this.voiceRateLimiter = voiceRateLimiter;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(CONNECT_TIMEOUT_SECONDS))
                .build();
        this.scheduler = Executors.newScheduledThreadPool(2, r -> {
            Thread thread = new Thread(r, "voice-ws-watchdog");
            thread.setDaemon(true);
            return thread;
        });
    }

    /**
     * 客户端握手成功后申请并发槽位、校验每分钟配额并建立至 ai-service 的内部 WebSocket 上行通道
     *
     * @param session 客户端 WebSocket 会话
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        WebSocketSession safeSession = new ConcurrentWebSocketSessionDecorator(
                session,
                SEND_TIME_LIMIT_MS,
                BUFFER_SIZE_LIMIT_BYTES
        );
        Long userId = (Long) session.getAttributes().get(VoiceStreamHandshakeInterceptor.ATTR_USER_ID);
        if (userId == null) {
            closeQuietly(safeSession, CloseStatus.POLICY_VIOLATION);
            return;
        }

        String slotId = UUID.randomUUID().toString();
        if (!voiceRateLimiter.tryAcquireStreamSlot(userId, slotId)) {
            sendErrorEvent(safeSession, "VOICE_CONCURRENT_LIMIT", "您当前有进行中的语音输入，已切换整段识别", "batch");
            closeQuietly(safeSession, CloseStatus.POLICY_VIOLATION);
            return;
        }

        try {
            voiceRateLimiter.checkAndConsumeMinuteQuota(userId);
        } catch (BusinessException ex) {
            voiceRateLimiter.releaseStreamSlot(userId, slotId);
            sendErrorEvent(safeSession, "VOICE_RATE_LIMIT", ex.getMessage(), "batch");
            closeQuietly(safeSession, CloseStatus.POLICY_VIOLATION);
            return;
        }

        BridgeContext context = new BridgeContext(safeSession, userId, slotId);
        bridges.put(session.getId(), context);

        try {
            String upstreamUri = buildUpstreamWsUri();
            String internalToken = appProperties.getAi().getInternalToken() == null
                    ? ""
                    : appProperties.getAi().getInternalToken().trim();
            WebSocket upstreamWs = httpClient.newWebSocketBuilder()
                    .connectTimeout(Duration.ofSeconds(CONNECT_TIMEOUT_SECONDS))
                    .header("X-Internal-Token", internalToken)
                    .buildAsync(URI.create(upstreamUri), new UpstreamListener(context))
                    .orTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .join();
            context.setUpstreamWs(upstreamWs);
            context.startTimers(scheduler, () -> handleTimeout(context));
        } catch (Exception ex) {
            log.warn("连接 ai-service 流式语音服务失败，userId={}，errType={}",
                    userId, ex.getClass().getSimpleName());
            sendErrorEvent(safeSession, "VOICE_UPSTREAM_CONNECT_FAILED", "实时语音识别暂不可用，已切换整段识别", "batch");
            cleanupContext(session.getId(), CloseStatus.SERVER_ERROR);
        }
    }

    /**
     * 透明转发客户端文本控制帧（start / stop / cancel）
     *
     * @param session 客户端会话
     * @param message 控制文本消息
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        BridgeContext context = bridges.get(session.getId());
        if (context == null || context.isClosed()) {
            return;
        }
        context.touchIdle(scheduler, () -> handleTimeout(context));
        String payload = message.getPayload();
        if (isStartControlFrame(payload)) {
            context.armFirstPartialWatchdog(scheduler, () -> onFirstPartialTimeout(context));
        }
        WebSocket upstream = context.getUpstreamWs();
        if (upstream != null) {
            upstream.sendText(payload, true);
        }
    }

    /**
     * 透明转发客户端二进制 PCM 音频帧（全程内存流转，不落盘）
     *
     * @param session 客户端会话
     * @param message 二进制音频帧
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Override
    protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) {
        BridgeContext context = bridges.get(session.getId());
        if (context == null || context.isClosed()) {
            return;
        }
        context.touchIdle(scheduler, () -> handleTimeout(context));
        WebSocket upstream = context.getUpstreamWs();
        if (upstream != null) {
            upstream.sendBinary(message.getPayload(), true);
        }
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        cleanupContext(session.getId(), CloseStatus.SERVER_ERROR);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        cleanupContext(session.getId(), status);
    }

    @Override
    public void destroy() {
        scheduler.shutdownNow();
    }

    private void onFirstPartialTimeout(BridgeContext context) {
        if (context.isClosed() || context.hasFirstResult()) {
            return;
        }
        sendErrorEvent(context.clientSession, "VOICE_FIRST_PARTIAL_TIMEOUT", "流式识别响应超时，已切换整段识别", "batch");
        cleanupContext(context.clientSession.getId(), CloseStatus.NORMAL);
    }

    private void handleTimeout(BridgeContext context) {
        if (context.isClosed()) {
            return;
        }
        sendErrorEvent(context.clientSession, "VOICE_SESSION_TIMEOUT", "语音会话超时已自动结束", "");
        cleanupContext(context.clientSession.getId(), CloseStatus.NORMAL);
    }

    private void cleanupContext(String sessionId, CloseStatus closeStatus) {
        BridgeContext context = bridges.remove(sessionId);
        if (context == null) {
            return;
        }
        context.close(closeStatus);
        voiceRateLimiter.releaseStreamSlot(context.userId, context.slotId);
    }

    private String buildUpstreamWsUri() {
        String baseUrl = appProperties.getAi().getServiceUrl();
        if (baseUrl == null || baseUrl.isBlank()) {
            baseUrl = "http://127.0.0.1:8000";
        }
        String trimmed = baseUrl.trim().replaceAll("/+$", "");
        if (trimmed.startsWith("https://")) {
            trimmed = "wss://" + trimmed.substring("https://".length());
        } else if (trimmed.startsWith("http://")) {
            trimmed = "ws://" + trimmed.substring("http://".length());
        }
        return trimmed + "/internal/ai/transcribe/stream";
    }

    private boolean isStartControlFrame(String payload) {
        if (payload == null || payload.isBlank()) {
            return false;
        }
        try {
            JsonNode node = objectMapper.readTree(payload);
            return "start".equalsIgnoreCase(node.path("type").asString(""));
        } catch (Exception ex) {
            return false;
        }
    }

    private void sendErrorEvent(WebSocketSession session, String code, String message, String fallback) {
        if (session == null || !session.isOpen()) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(Map.of(
                    "type", "error",
                    "code", code,
                    "message", message,
                    "fallback", fallback
            ));
            session.sendMessage(new TextMessage(json));
        } catch (Exception ignored) {
            // 会话已关闭时忽略发送失败
        }
    }

    private void closeQuietly(WebSocketSession session, CloseStatus status) {
        if (session != null && session.isOpen()) {
            try {
                session.close(status);
            } catch (Exception ignored) {
                // 忽略关闭异常
            }
        }
    }

    /**
     * 内部上游 WebSocket 消息监听器：将识别事件实时回推给客户端并驱动首候选超时取消
     *
     * @author xiaoqi
     * @date 2026-12-07
     */
    private final class UpstreamListener implements WebSocket.Listener {

        private final BridgeContext context;
        private final StringBuilder textBuffer = new StringBuilder();
        private final ByteArrayOutputStream binaryBuffer = new ByteArrayOutputStream();

        private UpstreamListener(BridgeContext context) {
            this.context = context;
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            textBuffer.append(data);
            if (last) {
                String fullText = textBuffer.toString();
                textBuffer.setLength(0);
                forwardUpstreamText(fullText);
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onBinary(WebSocket webSocket, ByteBuffer data, boolean last) {
            byte[] bytes = new byte[data.remaining()];
            data.get(bytes);
            binaryBuffer.writeBytes(bytes);
            if (last) {
                byte[] fullBytes = binaryBuffer.toByteArray();
                binaryBuffer.reset();
                try {
                    if (context.clientSession.isOpen()) {
                        context.clientSession.sendMessage(new BinaryMessage(fullBytes));
                    }
                } catch (Exception ignored) {
                    cleanupContext(context.clientSession.getId(), CloseStatus.SERVER_ERROR);
                }
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            cleanupContext(context.clientSession.getId(), CloseStatus.NORMAL);
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            if (!context.isClosed()) {
                sendErrorEvent(context.clientSession, "VOICE_UPSTREAM_ERROR", "实时语音识别中断，已切换整段识别", "batch");
                cleanupContext(context.clientSession.getId(), CloseStatus.SERVER_ERROR);
            }
        }

        private void forwardUpstreamText(String payload) {
            if (context.isClosed()) {
                return;
            }
            context.touchIdle(scheduler, () -> handleTimeout(context));
            try {
                JsonNode node = objectMapper.readTree(payload);
                String type = node.path("type").asString("");
                if ("partial".equals(type) || "final".equals(type) || "done".equals(type) || "error".equals(type)) {
                    context.markFirstResultReceived();
                }
            } catch (Exception ignored) {
                // 非 JSON 文本也继续透传
            }
            try {
                if (context.clientSession.isOpen()) {
                    context.clientSession.sendMessage(new TextMessage(payload));
                }
            } catch (Exception ignored) {
                cleanupContext(context.clientSession.getId(), CloseStatus.SERVER_ERROR);
            }
        }
    }

    /**
     * 单路语音桥接会话上下文，集中管理上下游通道及三个看门狗定时器生命周期
     */
    private static final class BridgeContext {

        private final WebSocketSession clientSession;
        private final Long userId;
        private final String slotId;
        private final AtomicBoolean closed = new AtomicBoolean(false);
        private final AtomicBoolean firstResultReceived = new AtomicBoolean(false);
        private volatile WebSocket upstreamWs;
        private volatile ScheduledFuture<?> idleFuture;
        private volatile ScheduledFuture<?> hardLimitFuture;
        private volatile ScheduledFuture<?> firstPartialFuture;

        private BridgeContext(WebSocketSession clientSession, Long userId, String slotId) {
            this.clientSession = clientSession;
            this.userId = userId;
            this.slotId = slotId;
        }

        private void setUpstreamWs(WebSocket upstreamWs) {
            this.upstreamWs = upstreamWs;
        }

        private WebSocket getUpstreamWs() {
            return upstreamWs;
        }

        private boolean isClosed() {
            return closed.get();
        }

        private boolean hasFirstResult() {
            return firstResultReceived.get();
        }

        private void markFirstResultReceived() {
            firstResultReceived.set(true);
            ScheduledFuture<?> future = this.firstPartialFuture;
            if (future != null) {
                future.cancel(false);
            }
        }

        private void startTimers(ScheduledExecutorService scheduler, Runnable onTimeout) {
            this.hardLimitFuture = scheduler.schedule(onTimeout, HARD_LIMIT_SECONDS, TimeUnit.SECONDS);
            touchIdle(scheduler, onTimeout);
        }

        private synchronized void touchIdle(ScheduledExecutorService scheduler, Runnable onTimeout) {
            if (closed.get()) {
                return;
            }
            if (this.idleFuture != null) {
                this.idleFuture.cancel(false);
            }
            this.idleFuture = scheduler.schedule(onTimeout, IDLE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }

        private synchronized void armFirstPartialWatchdog(ScheduledExecutorService scheduler, Runnable onTimeout) {
            if (closed.get() || firstResultReceived.get() || this.firstPartialFuture != null) {
                return;
            }
            this.firstPartialFuture = scheduler.schedule(onTimeout, FIRST_PARTIAL_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }

        private void close(CloseStatus closeStatus) {
            if (!closed.compareAndSet(false, true)) {
                return;
            }
            if (idleFuture != null) {
                idleFuture.cancel(false);
            }
            if (hardLimitFuture != null) {
                hardLimitFuture.cancel(false);
            }
            if (firstPartialFuture != null) {
                firstPartialFuture.cancel(false);
            }
            if (upstreamWs != null) {
                try {
                    upstreamWs.sendClose(WebSocket.NORMAL_CLOSURE, "closed");
                } catch (Exception ignored) {
                    upstreamWs.abort();
                }
            }
            if (clientSession.isOpen()) {
                try {
                    clientSession.close(closeStatus == null ? CloseStatus.NORMAL : closeStatus);
                } catch (Exception ignored) {
                    // 忽略关闭异常
                }
            }
        }
    }
}
