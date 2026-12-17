package com.aihealth.module.consult.service;

import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.ObjectMapper;

/**
 * 基于 Spring MVC SseEmitter 的流式输出实现
 *
 * @author xiaoqi
 * @date 2026-12-16
 */
@Slf4j
public class SseEmitterStreamSink implements ConsultStreamSink {

    private final SseEmitter emitter;
    private final ObjectMapper objectMapper;
    private final AtomicBoolean terminal = new AtomicBoolean(false);
    private volatile Runnable abortAction;
    private volatile boolean abortPending = false;

    public SseEmitterStreamSink(SseEmitter emitter, ObjectMapper objectMapper) {
        this.emitter = emitter;
        this.objectMapper = objectMapper;
        emitter.onTimeout(this::triggerAbort);
        emitter.onError(ex -> triggerAbort());
        emitter.onCompletion(() -> {
            // 正常结束已标记终态，其余完成均按下游断开处理
            if (!terminal.get()) {
                triggerAbort();
            }
        });
    }

    @Override
    public void event(String name, Object payload) {
        if (terminal.get()) {
            return;
        }
        try {
            String json = payload instanceof String text ? text : objectMapper.writeValueAsString(payload);
            emitter.send(SseEmitter.event().name(name).data(json, MediaType.TEXT_PLAIN));
        } catch (Exception ex) {
            triggerAbort();
        }
    }

    @Override
    public void comment(String text) {
        if (terminal.get()) {
            return;
        }
        try {
            emitter.send(SseEmitter.event().comment(text));
        } catch (Exception ex) {
            triggerAbort();
        }
    }

    @Override
    public void complete() {
        if (terminal.compareAndSet(false, true)) {
            emitter.complete();
        }
    }

    @Override
    public void onAbort(Runnable onAbort) {
        this.abortAction = onAbort;
        if (abortPending) {
            runAbortOnce();
        }
    }

    private void triggerAbort() {
        if (terminal.compareAndSet(false, true)) {
            runAbortOnce();
        }
    }

    private synchronized void runAbortOnce() {
        Runnable action = abortAction;
        if (action == null) {
            abortPending = true;
            return;
        }
        abortAction = null;
        abortPending = false;
        action.run();
    }
}
