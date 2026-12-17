package com.aihealth.module.consult.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.config.AppProperties;
import com.aihealth.module.consult.client.AiConsultGatewayClient;
import com.aihealth.module.consult.client.AiConsultGatewayRequest;
import com.aihealth.module.consult.client.AiConsultGatewayResponse;
import com.aihealth.module.consult.client.ConsultStreamGateway;
import com.aihealth.module.consult.dto.ConsultAskDTO;
import com.aihealth.module.consult.dto.ConsultCancelDTO;
import com.aihealth.module.consult.entity.ConsultAskRequest;
import com.aihealth.module.consult.entity.ConsultMessage;
import com.aihealth.module.consult.entity.ConsultMessageAttachment;
import com.aihealth.module.consult.entity.ConsultSession;
import com.aihealth.module.consult.enums.ConsultSessionType;
import com.aihealth.module.consult.mapper.ConsultMessageAttachmentMapper;
import com.aihealth.module.consult.mapper.ConsultMessageMapper;
import com.aihealth.module.consult.mapper.ConsultSessionMapper;
import com.aihealth.module.consult.service.impl.ConsultStreamServiceImpl;
import com.aihealth.module.consult.vo.ConsultCancelVO;
import com.aihealth.module.consult.vo.ConsultReplyVO;
import com.aihealth.module.consult.vo.ConsultSummaryCardVO;
import com.aihealth.module.library.service.HealthLibraryService;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import java.io.BufferedReader;
import java.io.StringReader;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * AI 文本问诊流式服务测试（幂等回放、冲突拒绝、结果落库、断流与取消）
 *
 * @author xiaoqi
 * @date 2026-12-16
 */
@ExtendWith(MockitoExtension.class)
class ConsultStreamServiceImplTest {

    private static final String REQUEST_ID = "req_1734400000000_abcd1234";
    private static final String QUESTION = "感冒期间可以吃鸡蛋吗？";

    @Mock
    private ConsultAskRequestService askRequestService;
    @Mock
    private ConsultTextRateLimiter rateLimiter;
    @Mock
    private ConsultGatewayContextAssembler contextAssembler;
    @Mock
    private ConsultStreamGateway streamGateway;
    @Mock
    private AiConsultGatewayClient aiConsultGatewayClient;
    @Mock
    private ConsultSessionMapper consultSessionMapper;
    @Mock
    private ConsultMessageMapper consultMessageMapper;
    @Mock
    private ConsultMessageAttachmentMapper attachmentMapper;
    @Mock
    private HealthLibraryService healthLibraryService;

    private AppProperties appProperties;
    private ObjectMapper objectMapper;
    private ConsultStreamServiceImpl service;

    @BeforeAll
    static void initMyBatisPlusLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ConsultSession.class);
        TableInfoHelper.initTableInfo(assistant, ConsultMessage.class);
        TableInfoHelper.initTableInfo(assistant, ConsultAskRequest.class);
    }

    @BeforeEach
    void setUp() {
        appProperties = new AppProperties();
        appProperties.getAi().setProvider("mock");
        appProperties.getAi().setFallbackEnabled(true);
        objectMapper = new ObjectMapper();
        TransactionTemplate transactionTemplate = new TransactionTemplate(new AbstractPlatformTransactionManager() {
            @Override
            protected Object doGetTransaction() {
                return new Object();
            }

            @Override
            protected void doBegin(Object transaction, TransactionDefinition definition) {
            }

            @Override
            protected void doCommit(DefaultTransactionStatus status) {
            }

            @Override
            protected void doRollback(DefaultTransactionStatus status) {
            }
        });
        service = new ConsultStreamServiceImpl(
                askRequestService,
                rateLimiter,
                contextAssembler,
                streamGateway,
                aiConsultGatewayClient,
                consultSessionMapper,
                consultMessageMapper,
                attachmentMapper,
                healthLibraryService,
                transactionTemplate,
                objectMapper,
                appProperties,
                Runnable::run
        );
    }

    @AfterEach
    void tearDown() {
        service.destroy();
    }

    @Test
    @DisplayName("显式重试应复用原会话与用户消息，不重复落库或绑定附件")
    void shouldRetryByReusingOriginalMessage() {
        ConsultAskRequest failed = processingRecord();
        failed.setStatus("FAILED");
        ConsultAskRequest retried = processingRecord();
        retried.setAttemptNo(2);
        when(askRequestService.find(101L, REQUEST_ID)).thenReturn(Optional.of(failed), Optional.of(retried));
        when(askRequestService.payloadHash(any(), any(), any(), any(), any())).thenReturn("hash");
        when(askRequestService.claimRetry(failed)).thenReturn(true);
        ConsultGatewayContextAssembler.Preflight preflight = new ConsultGatewayContextAssembler.Preflight(
                List.of(), List.of(), ConsultSessionType.GENERAL_QA, null);
        when(contextAssembler.preflight(eq(101L), any(), any(), any())).thenReturn(preflight);
        when(rateLimiter.tryAcquireStreamSlot(anyLong(), anyString())).thenReturn(true);
        ConsultSession session = ConsultSession.create(101L, "感冒期间饮食注意",
                "GENERAL_QA", LocalDateTime.now());
        session.setId(500L);
        when(consultSessionMapper.selectById(500L)).thenReturn(session);
        ConsultMessage userMessage = ConsultMessage.ofUser(500L, 101L, QUESTION, LocalDateTime.now());
        userMessage.setId(600L);
        when(consultMessageMapper.selectById(600L)).thenReturn(userMessage);
        when(contextAssembler.loadHistoryBefore(500L, 101L, 600L)).thenReturn(List.of());
        stubRetryGateway();
        AiConsultGatewayResponse response = new AiConsultGatewayResponse(
                "TEXT", "感冒期间可以适量吃鸡蛋。", null, "",
                "以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。", "mock", false);
        when(aiConsultGatewayClient.consult(any())).thenReturn(response);
        ConsultMessage saved = ConsultMessage.ofAssistant(
                500L, 101L, response.answerText(), "TEXT", null, "", response.disclaimer(), "mock", 1,
                LocalDateTime.now());
        saved.setId(9004L);
        when(askRequestService.saveCompleted(eq(101L), eq(1L), eq(2), any(), any())).thenReturn(saved);

        RecordingSink sink = new RecordingSink();
        service.startStream(
                101L,
                new ConsultAskDTO(null, null, QUESTION, null, null, REQUEST_ID, true),
                sink);

        assertThat(sink.eventNames()).containsExactly("meta", "stage", "done");
        assertThat(((ConsultReplyVO) sink.find("done")).messageId()).isEqualTo(9004L);
        verify(askRequestService).claimRetry(failed);
        verify(consultSessionMapper, never()).insert(any(ConsultSession.class));
        verify(consultMessageMapper, never()).insert(any(ConsultMessage.class));
        verify(attachmentMapper, never()).insert(any(ConsultMessageAttachment.class));
        verify(healthLibraryService, never()).markConsultFilesBound(anyLong(), any(), anyLong());
    }

    @Test
    @DisplayName("已完成请求再次到达时仅回放 meta 与 done，不重复调用模型或消耗配额")
    void shouldReplayCompletedRequestWithoutRegenerating() {
        ConsultAskRequest record = completedRecord();
        ConsultReplyVO replay = replyVO("TEXT");
        when(askRequestService.find(101L, REQUEST_ID)).thenReturn(Optional.of(record));
        when(askRequestService.payloadHash(any(), any(), any(), any(), any())).thenReturn(record.getPayloadHash());
        when(askRequestService.replay(101L, record)).thenReturn(replay);

        RecordingSink sink = new RecordingSink();
        service.startStream(101L, askDTO(null), sink);

        assertThat(sink.eventNames()).containsExactly("meta", "done");
        assertThat(sink.find("done")).isSameAs(replay);
        verify(rateLimiter, never()).checkAndConsumeMinuteQuota(anyLong());
        verify(aiConsultGatewayClient, never()).consult(any());
    }

    @Test
    @DisplayName("同一请求标识但载荷不一致时应返回冲突错误")
    void shouldRejectChangedPayloadWithConflict() {
        ConsultAskRequest record = completedRecord();
        when(askRequestService.find(101L, REQUEST_ID)).thenReturn(Optional.of(record));
        when(askRequestService.payloadHash(any(), any(), any(), any(), any())).thenReturn("different-hash");

        assertThatThrownBy(() -> service.startStream(101L, askDTO(null), new RecordingSink()))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getCode())
                .isEqualTo(ErrorCode.CONFLICT.getCode());
    }

    @Test
    @DisplayName("处理中的重复请求应返回处理中错误且不重复调用模型")
    void shouldRejectDuplicateWhileProcessing() {
        ConsultAskRequest record = processingRecord();
        record.setStatus("PROCESSING");
        when(askRequestService.find(101L, REQUEST_ID)).thenReturn(Optional.of(record));
        when(askRequestService.payloadHash(any(), any(), any(), any(), any())).thenReturn(record.getPayloadHash());

        assertThatThrownBy(() -> service.startStream(101L, askDTO(null), new RecordingSink()))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getCode())
                .isEqualTo(ErrorCode.REQUEST_PROCESSING.getCode());
        verify(aiConsultGatewayClient, never()).consult(any());
    }

    @Test
    @DisplayName("离线模式应按 meta、阶段、done 顺序返回并保存回复")
    void shouldRunMockStreamAndPersistReply() {
        stubNewRequestPreparation();
        AiConsultGatewayResponse response = new AiConsultGatewayResponse(
                "TEXT", "感冒期间可以适量吃鸡蛋。", null, "", "以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。",
                "mock", false);
        when(aiConsultGatewayClient.consult(any())).thenReturn(response);
        ConsultMessage saved = ConsultMessage.ofAssistant(
                500L, 101L, response.answerText(), "TEXT", null, "", response.disclaimer(), "mock", 1,
                LocalDateTime.now());
        saved.setId(9001L);
        when(askRequestService.saveCompleted(anyLong(), anyLong(), anyInt(), any(), any())).thenReturn(saved);

        RecordingSink sink = new RecordingSink();
        service.startStream(101L, askDTO(null), sink);

        assertThat(sink.eventNames()).containsExactly("meta", "stage", "done");
        ConsultReplyVO done = (ConsultReplyVO) sink.find("done");
        assertThat(done.replyType()).isEqualTo("TEXT");
        assertThat(done.requestId()).isEqualTo(REQUEST_ID);
        assertThat(done.messageId()).isEqualTo(9001L);
        assertThat(done.summaryCard()).isNull();
        verify(rateLimiter).checkAndConsumeMinuteQuota(101L);
        verify(rateLimiter).tryAcquireStreamSlot(101L, REQUEST_ID + ":1");
    }

    @Test
    @DisplayName("在线流式代理应转发阶段与正文增量，并在 result 后落库发送 done")
    void shouldForwardUpstreamStagesAndDeltasThenDone() throws Exception {
        appProperties.getAi().setProvider("rag");
        stubNewRequestPreparation();
        stubRetryGateway();
        ConsultSummaryCardVO card = new ConsultSummaryCardVO(
                "健康参考分析", List.of("注意清淡饮食"), List.of(), List.of("NEARBY_HOSPITAL"), "持续不适请就诊。", "");
        String resultJson = objectMapper.writeValueAsString(new AiConsultGatewayResponse(
                "ANALYSIS", "第一句。第二句。", card, "",
                "以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。", "rag", false));
        String frames = "event: stage\ndata: {\"stage\":\"generating\",\"label\":\"正在整理回答…\"}\n\n"
                + "event: delta\ndata: {\"content\":\"第一句。\"}\n\n"
                + "event: delta\ndata: {\"content\":\"第二句。\"}\n\n"
                + "event: result\ndata: " + resultJson + "\n\n";
        when(streamGateway.open(any())).thenReturn(upstream(frames));
        ConsultMessage saved = ConsultMessage.ofAssistant(
                500L, 101L, "第一句。第二句。", "ANALYSIS", "{}", "", "以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。",
                "rag", 2, LocalDateTime.now());
        saved.setId(9002L);
        when(askRequestService.saveCompleted(anyLong(), anyLong(), anyInt(), any(), any())).thenReturn(saved);

        RecordingSink sink = new RecordingSink();
        service.startStream(101L, askDTO(null), sink);

        assertThat(sink.eventNames()).containsExactly("meta", "stage", "delta", "delta", "done");
        ConsultReplyVO done = (ConsultReplyVO) sink.find("done");
        assertThat(done.replyType()).isEqualTo("ANALYSIS");
        assertThat(done.answerText()).isEqualTo("第一句。第二句。");
        assertThat(done.requestId()).isEqualTo(REQUEST_ID);
        verify(aiConsultGatewayClient, never()).consult(any());
    }

    @Test
    @DisplayName("上游无 result 直接断流时应发送 error 且不发送 done")
    void shouldSendErrorWhenUpstreamEndsWithoutResult() throws Exception {
        appProperties.getAi().setProvider("rag");
        stubNewRequestPreparation();
        stubRetryGateway();
        when(streamGateway.open(any())).thenReturn(upstream(
                "event: delta\ndata: {\"content\":\"半句。\"}\n\n"));

        RecordingSink sink = new RecordingSink();
        service.startStream(101L, askDTO(null), sink);

        assertThat(sink.eventNames()).containsExactly("meta", "delta", "error");
        @SuppressWarnings("unchecked")
        Map<String, Object> error = (Map<String, Object>) sink.find("error");
        assertThat(error.get("code")).isEqualTo("AI_UPSTREAM_ERROR");
        assertThat(error.get("requestId")).isEqualTo(REQUEST_ID);
        verify(askRequestService).markFailed(anyLong(), eq(1));
    }

    @Test
    @DisplayName("上游连接失败且正文未发出时应返回明确降级的文本结果")
    void shouldFallbackWhenUpstreamUnavailableBeforeBody() throws Exception {
        appProperties.getAi().setProvider("rag");
        stubNewRequestPreparation();
        stubRetryGateway();
        when(streamGateway.open(any())).thenThrow(new RuntimeException("connect failed"));
        AiConsultGatewayResponse fallback = new AiConsultGatewayResponse(
                "TEXT", "当前智能分析服务暂不可用。", null, "",
                "以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。", "fallback", true);
        when(aiConsultGatewayClient.fallback(any())).thenReturn(fallback);
        ConsultMessage saved = ConsultMessage.ofAssistant(
                500L, 101L, fallback.answerText(), "TEXT", null, "", fallback.disclaimer(), "fallback", 1,
                LocalDateTime.now());
        saved.setId(9003L);
        when(askRequestService.saveCompleted(anyLong(), anyLong(), anyInt(), any(), any())).thenReturn(saved);

        RecordingSink sink = new RecordingSink();
        service.startStream(101L, askDTO(null), sink);

        assertThat(sink.eventNames()).containsExactly("meta", "done");
        ConsultReplyVO done = (ConsultReplyVO) sink.find("done");
        assertThat(done.degraded()).isTrue();
        assertThat(done.replyType()).isEqualTo("TEXT");
    }

    @Test
    @DisplayName("停止生成应返回数据库终态并允许重复调用")
    void shouldCancelIdempotently() {
        ConsultAskRequest cancelled = processingRecord();
        cancelled.setStatus("CANCELLED");
        when(askRequestService.cancel(101L, REQUEST_ID)).thenReturn(cancelled);

        ConsultCancelVO result = service.cancel(101L, new ConsultCancelDTO(REQUEST_ID));

        assertThat(result.requestId()).isEqualTo(REQUEST_ID);
        assertThat(result.status()).isEqualTo("CANCELLED");
    }

    private void stubNewRequestPreparation() {
        when(askRequestService.find(101L, REQUEST_ID)).thenReturn(Optional.empty());
        when(askRequestService.payloadHash(any(), any(), any(), any(), any())).thenReturn("hash");
        ConsultAskRequest record = processingRecord();
        when(askRequestService.insertProcessing(eq(101L), eq(REQUEST_ID), eq("hash"), eq(1))).thenReturn(record);
        ConsultGatewayContextAssembler.Preflight preflight = new ConsultGatewayContextAssembler.Preflight(
                List.of(), List.of(), ConsultSessionType.GENERAL_QA, null);
        when(contextAssembler.preflight(eq(101L), any(), any(), any())).thenReturn(preflight);
        when(contextAssembler.loadHistoryBefore(anyLong(), eq(101L), any())).thenReturn(List.of());
        when(rateLimiter.tryAcquireStreamSlot(anyLong(), anyString())).thenReturn(true);
        doAnswer(inv -> {
            ConsultSession session = inv.getArgument(0);
            session.setId(500L);
            return 1;
        }).when(consultSessionMapper).insert(any(ConsultSession.class));
        doAnswer(inv -> {
            ConsultMessage message = inv.getArgument(0);
            message.setId(600L);
            return 1;
        }).when(consultMessageMapper).insert(any(ConsultMessage.class));
    }

    private void stubRetryGateway() {
        when(contextAssembler.buildRequest(anyLong(), any(), anyString(), any(), any(), any()))
                .thenReturn(new AiConsultGatewayRequest(
                        101L, "GENERAL_QA", QUESTION, List.of(), null, List.of(), List.of()));
    }

    private ConsultStreamGateway.UpstreamStream upstream(String body) {
        BufferedReader reader = new BufferedReader(new StringReader(body));
        return new ConsultStreamGateway.UpstreamStream() {
            @Override
            public int statusCode() {
                return 200;
            }

            @Override
            public String contentType() {
                return "text/event-stream; charset=utf-8";
            }

            @Override
            public BufferedReader reader() {
                return reader;
            }

            @Override
            public void close() {
            }
        };
    }

    private ConsultAskDTO askDTO(Long sessionId) {
        return new ConsultAskDTO(sessionId, null, QUESTION, null, null, REQUEST_ID, null);
    }

    private ConsultAskRequest completedRecord() {
        ConsultAskRequest record = processingRecord();
        record.setStatus("COMPLETED");
        record.setAssistantMessageId(9001L);
        return record;
    }

    private ConsultAskRequest processingRecord() {
        return ConsultAskRequest.builder()
                .id(1L)
                .userId(101L)
                .clientRequestId(REQUEST_ID)
                .payloadHash("hash")
                .status("PROCESSING")
                .attemptNo(1)
                .sessionId(500L)
                .userMessageId(600L)
                .leaseExpireAt(LocalDateTime.now().plusSeconds(210))
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
    }

    private ConsultReplyVO replyVO(String replyType) {
        return ConsultReplyVO.builder()
                .sessionId(500L)
                .userMessageId(600L)
                .messageId(9001L)
                .sessionTitle("感冒期间饮食注意")
                .sessionType("GENERAL_QA")
                .replyType(replyType)
                .answerText("示例正文。")
                .summaryCard(null)
                .urgentNotice("")
                .disclaimer("以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。")
                .degraded(false)
                .createdAt("2026-12-16 10:00:00")
                .requestId(REQUEST_ID)
                .build();
    }

    /** 记录所有 SSE 事件的测试输出通道 */
    private static final class RecordingSink implements ConsultStreamSink {

        private final List<String> names = new ArrayList<>();
        private final List<Object> payloads = new ArrayList<>();
        private boolean completed;
        private Runnable abortAction;

        @Override
        public void event(String name, Object payload) {
            names.add(name);
            payloads.add(payload);
        }

        @Override
        public void comment(String text) {
        }

        @Override
        public void complete() {
            completed = true;
        }

        @Override
        public void onAbort(Runnable onAbort) {
            this.abortAction = onAbort;
        }

        private List<String> eventNames() {
            return names;
        }

        private Object find(String name) {
            int index = names.indexOf(name);
            return index < 0 ? null : payloads.get(index);
        }

        private boolean isCompleted() {
            return completed;
        }

        private Runnable abortAction() {
            return abortAction;
        }
    }
}
