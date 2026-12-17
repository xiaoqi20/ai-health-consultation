package com.aihealth.module.consult.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aihealth.common.cache.HotspotRedisClient;
import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.PageVO;
import com.aihealth.config.AppProperties;
import com.aihealth.module.consult.client.AiConsultGatewayClient;
import com.aihealth.module.consult.client.AiConsultGatewayRequest;
import com.aihealth.module.consult.client.AiVoiceGatewayClient;
import com.aihealth.module.consult.dto.ConsultAskDTO;
import com.aihealth.module.consult.entity.ConsultAskRequest;
import com.aihealth.module.consult.entity.ConsultMessage;
import com.aihealth.module.consult.entity.ConsultMessageAttachment;
import com.aihealth.module.consult.entity.ConsultSession;
import com.aihealth.module.consult.entity.DailyHealthTip;
import com.aihealth.module.consult.mapper.ConsultAskRequestMapper;
import com.aihealth.module.consult.mapper.ConsultMessageAttachmentMapper;
import com.aihealth.module.consult.mapper.ConsultMessageMapper;
import com.aihealth.module.consult.mapper.ConsultSessionMapper;
import com.aihealth.module.consult.mapper.DailyHealthTipMapper;
import com.aihealth.module.consult.service.ConsultAskRequestService;
import com.aihealth.module.consult.service.ConsultGatewayContextAssembler;
import com.aihealth.module.consult.service.ConsultTextRateLimiter;
import com.aihealth.module.consult.service.DailyHealthTipCache;
import com.aihealth.module.consult.service.impl.ConsultServiceImpl;
import com.aihealth.module.consult.vo.ConsultHomeVO;
import com.aihealth.module.consult.vo.ConsultMessageVO;
import com.aihealth.module.consult.vo.ConsultReplyVO;
import com.aihealth.module.consult.vo.ConsultSessionVO;
import com.aihealth.module.consult.vo.VoiceTranscribeVO;
import com.aihealth.module.health.service.HealthDataService;
import com.aihealth.module.library.service.HealthLibraryService;
import com.aihealth.module.library.vo.HealthDocVO;
import com.aihealth.module.library.vo.HealthFileVO;
import com.aihealth.module.profile.service.HealthProfileService;
import com.aihealth.module.profile.vo.AllergyItemVO;
import com.aihealth.module.profile.vo.BasicInfoVO;
import com.aihealth.module.profile.vo.HealthArchiveVO;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

/**
 * AI 健康问一问服务单元测试（覆盖首页兜底、档案授权边界、资料引用、高危提示与会话防越权）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@ExtendWith(MockitoExtension.class)
class ConsultServiceImplTest {

    @Mock
    private ConsultSessionMapper consultSessionMapper;
    @Mock
    private ConsultMessageMapper consultMessageMapper;
    @Mock
    private ConsultMessageAttachmentMapper attachmentMapper;
    @Mock
    private DailyHealthTipMapper dailyHealthTipMapper;
    @Mock
    private ConsultAskRequestMapper askRequestMapper;
    @Mock
    private HealthProfileService healthProfileService;
    @Mock
    private HealthLibraryService healthLibraryService;
    @Mock
    private HealthDataService healthDataService;
    @Mock
    private ObjectProvider<StringRedisTemplate> redisTemplateProvider;
    @Mock
    private AiVoiceGatewayClient aiVoiceGatewayClient;

    private AiConsultGatewayClient gatewayClient;
    private VoiceRateLimiter voiceRateLimiter;
    private AudioMetaInspector audioMetaInspector;

    private ConsultServiceImpl consultService;

    @BeforeAll
    static void initMyBatisPlusLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ConsultSession.class);
        TableInfoHelper.initTableInfo(assistant, ConsultMessage.class);
        TableInfoHelper.initTableInfo(assistant, ConsultMessageAttachment.class);
        TableInfoHelper.initTableInfo(assistant, ConsultAskRequest.class);
        TableInfoHelper.initTableInfo(assistant, DailyHealthTip.class);
    }

    @BeforeEach
    void setUp() {
        AppProperties properties = new AppProperties();
        properties.getAi().setProvider("mock");
        gatewayClient = Mockito.spy(new AiConsultGatewayClient(RestClient.create(), properties));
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
        ObjectMapper objectMapper = new ObjectMapper();
        AppProperties cacheProps = new AppProperties();
        cacheProps.getCache().setRedisEnabled(false);
        HotspotRedisClient redisClient = new HotspotRedisClient(redisTemplateProvider, cacheProps, objectMapper, Runnable::run);
        DailyHealthTipCache dailyHealthTipCache = new DailyHealthTipCache(
                dailyHealthTipMapper, redisClient, cacheProps, objectMapper);
        voiceRateLimiter = new VoiceRateLimiter();
        audioMetaInspector = new AudioMetaInspector();
        ConsultGatewayContextAssembler contextAssembler =
                new ConsultGatewayContextAssembler(healthProfileService, healthLibraryService, consultMessageMapper);
        ConsultAskRequestService askRequestService = new ConsultAskRequestService(
                askRequestMapper, consultSessionMapper, consultMessageMapper, transactionTemplate, objectMapper);
        ConsultTextRateLimiter consultTextRateLimiter = new ConsultTextRateLimiter();
        consultService = new ConsultServiceImpl(
                consultSessionMapper,
                consultMessageMapper,
                attachmentMapper,
                dailyHealthTipCache,
                healthProfileService,
                healthLibraryService,
                healthDataService,
                gatewayClient,
                objectMapper,
                transactionTemplate,
                voiceRateLimiter,
                audioMetaInspector,
                aiVoiceGatewayClient,
                contextAssembler,
                askRequestService,
                consultTextRateLimiter
        );
    }

    @Test
    @DisplayName("首页接口在数据库无运营配置时应返回安全兜底小常识与空预警，并透传档案授权态")
    void shouldReturnFallbackHomeDataAndNoFakeWarning() {
        when(dailyHealthTipMapper.selectList(any())).thenReturn(List.of());
        when(healthProfileService.getHealthArchive(101L)).thenReturn(new HealthArchiveVO(
                new BasicInfoVO("张三", "MALE", "A", new BigDecimal("175.0"), new BigDecimal("68.0"), false),
                List.of(), List.of(), List.of()
        ));
        when(healthDataService.getLatestUnreadWarningSummary(101L)).thenReturn("");

        ConsultHomeVO home = consultService.getHome(101L);

        assertThat(home.warningText()).isEmpty();
        assertThat(home.aiReadAuthorized()).isFalse();
        assertThat(home.dailyTip().title()).contains("合理用药");
        assertThat(home.quickPrompts()).hasSize(3);
    }

    @Test
    @DisplayName("发起提问应严格校验资料与附件并按档案授权状态输出溯源，且绝不含诊断概率")
    void shouldRespectAiReadAuthAndTraceReferencesSafely() {
        HealthDocVO doc = new HealthDocVO(
                12L, "门诊血常规报告", "LAB_REPORT", "检验报告",
                "2026-11-28", "白细胞略偏高", "NONE", "2026-11-28 10:00:00", List.of()
        );
        HealthFileVO file = new HealthFileVO(
                88L, "胸片.png", "png", "image/png", 1024L, "/api/app/library/files/88/download"
        );
        when(healthLibraryService.listOwnedDocsByIds(101L, List.of(12L))).thenReturn(List.of(doc));
        when(healthLibraryService.listOwnedConsultFilesByIds(101L, List.of(88L))).thenReturn(List.of(file));

        doAnswer(inv -> {
            ConsultSession session = inv.getArgument(0);
            session.setId(500L);
            return 1;
        }).when(consultSessionMapper).insert(any(ConsultSession.class));

        AtomicLong msgSeq = new AtomicLong(1000L);
        doAnswer(inv -> {
            ConsultMessage msg = inv.getArgument(0);
            msg.setId(msgSeq.incrementAndGet());
            return 1;
        }).when(consultMessageMapper).insert(any(ConsultMessage.class));

        // 1、授权开启时：references 应包含 LIBRARY_DOC / UPLOAD_FILE / PROFILE
        when(healthProfileService.getHealthArchive(101L)).thenReturn(new HealthArchiveVO(
                new BasicInfoVO("测试用户", "FEMALE", "O", new BigDecimal("162.0"), new BigDecimal("52.0"), true),
                List.of(new AllergyItemVO(1L, "青霉素")),
                List.of(),
                List.of()
        ));

        ConsultReplyVO reply1 = consultService.ask(101L, new ConsultAskDTO(
                null,
                "GENERAL_QA",
                "请帮我结合血常规和胸片看下需要注意什么",
                List.of(12L),
                List.of(88L),
                null,
                null
        ));

        assertThat(reply1.sessionId()).isEqualTo(500L);
        assertThat(reply1.sessionType()).isEqualTo("RECORD_ANALYSIS");
        assertThat(reply1.replyType()).isEqualTo("ANALYSIS");
        assertThat(reply1.urgentNotice()).isEmpty();
        assertThat(reply1.disclaimer()).contains("不能替代");
        assertThat(reply1.answerText()).doesNotContain("90%").doesNotContain("确诊");
        assertThat(reply1.summaryCard()).isNotNull();
        assertThat(reply1.summaryCard().references())
                .extracting("sourceType")
                .containsExactly("LIBRARY_DOC", "UPLOAD_FILE", "PROFILE");
        assertThat(reply1.summaryCard().focusPoints()).anyMatch(p -> p.contains("青霉素"));
        verify(healthLibraryService).markConsultFilesBound(eq(101L), eq(List.of(88L)), any());

        // 2、关闭授权并追问高危症状时：应独立输出 URGENT 安全提醒且不再绑定普通卡片
        ConsultSession existingSession = new ConsultSession();
        existingSession.setId(500L);
        existingSession.setUserId(101L);
        existingSession.setTitle("请帮我结合血常规...");
        existingSession.setSessionType("RECORD_ANALYSIS");
        existingSession.setMessageCount(2);
        when(consultSessionMapper.selectById(500L)).thenReturn(existingSession);
        when(consultMessageMapper.selectList(any())).thenReturn(List.of());
        when(healthLibraryService.listOwnedDocsByIds(101L, List.of())).thenReturn(List.of());
        when(healthLibraryService.listOwnedConsultFilesByIds(101L, List.of())).thenReturn(List.of());
        when(healthProfileService.getHealthArchive(101L)).thenReturn(new HealthArchiveVO(
                new BasicInfoVO("测试用户", "FEMALE", "O", null, null, false),
                List.of(new AllergyItemVO(1L, "青霉素")),
                List.of(),
                List.of()
        ));

        ConsultReplyVO reply2 = consultService.ask(101L, new ConsultAskDTO(
                500L,
                "SYMPTOM_ANALYSIS",
                "现在突然感觉胸痛而且有点呼吸困难",
                List.of(),
                List.of(),
                null,
                null
        ));

        assertThat(reply2.replyType()).isEqualTo("URGENT");
        assertThat(reply2.summaryCard()).isNull();
        assertThat(reply2.urgentNotice()).contains("急危重症").contains("急诊");
        // 验证两轮问答均走数据库原子自增（每轮 2 次 update：用户消息 +1、AI 消息 +1），禁止用覆盖写回
        verify(consultSessionMapper, times(4)).update(isNull(), any());
        verify(consultSessionMapper, never()).updateById(any(ConsultSession.class));
    }

    @Test
    @DisplayName("访问或删除他人问诊会话应被 40300 拦截，本人可正常查看与逻辑删除")
    void shouldEnforceSessionOwnershipOnMessagesAndDelete() {
        ConsultSession otherSession = new ConsultSession();
        otherSession.setId(701L);
        otherSession.setUserId(202L);
        when(consultSessionMapper.selectById(701L)).thenReturn(otherSession);

        assertThatThrownBy(() -> consultService.listSessionMessages(101L, 701L))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo(ErrorCode.FORBIDDEN.getCode()));

        assertThatThrownBy(() -> consultService.deleteSession(101L, 701L))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo(ErrorCode.FORBIDDEN.getCode()));

        // 本人会话列表与消息明细回看
        ConsultSession ownSession = new ConsultSession();
        ownSession.setId(702L);
        ownSession.setUserId(101L);
        ownSession.setTitle("喉咙不适咨询");
        ownSession.setSessionType("SYMPTOM_ANALYSIS");
        ownSession.setLastMessagePreview("注意温水休息");
        ownSession.setMessageCount(2);
        ownSession.setLastActiveAt(LocalDateTime.now());
        ownSession.setCreatedAt(LocalDateTime.now());
        when(consultSessionMapper.selectById(702L)).thenReturn(ownSession);

        doAnswer(inv -> {
            Page<ConsultSession> page = inv.getArgument(0);
            page.setRecords(List.of(ownSession));
            page.setTotal(1L);
            return page;
        }).when(consultSessionMapper).selectPage(any(), any());

        PageVO<ConsultSessionVO> page = consultService.listSessions(101L, 1, 20);
        assertThat(page.total()).isEqualTo(1L);
        assertThat(page.list().get(0).title()).isEqualTo("喉咙不适咨询");

        ConsultMessage userMsg = new ConsultMessage();
        userMsg.setId(1L);
        userMsg.setSessionId(702L);
        userMsg.setRole("USER");
        userMsg.setContent("嗓子有点干痛");
        userMsg.setStatus("SUCCESS");
        userMsg.setCreatedAt(LocalDateTime.now());

        // 模拟历史库中未记录 replyType 的旧 AI 消息（含旧默认红色 urgentNotice），验证回看时兼容清洗且不误触发 URGENT
        ConsultMessage legacyAiMsg = new ConsultMessage();
        legacyAiMsg.setId(2L);
        legacyAiMsg.setSessionId(702L);
        legacyAiMsg.setRole("ASSISTANT");
        legacyAiMsg.setContent("建议多喝温水并注意休息。");
        legacyAiMsg.setReplyType("");
        legacyAiMsg.setSummaryCardJson("""
                {"title":"健康参考分析","focusPoints":["注意补水"],"references":[],"nextStepActions":["EXP_CONSULT"],"urgentNotice":"若出现持续高热请急诊就医"}
                """);
        legacyAiMsg.setUrgentNotice("");
        legacyAiMsg.setDisclaimer("以上内容仅供健康参考");
        legacyAiMsg.setStatus("SUCCESS");
        legacyAiMsg.setCreatedAt(LocalDateTime.now());

        when(consultMessageMapper.selectList(any())).thenReturn(List.of(userMsg, legacyAiMsg));
        when(attachmentMapper.selectList(any())).thenReturn(List.of());

        List<ConsultMessageVO> messages = consultService.listSessionMessages(101L, 702L);
        assertThat(messages).hasSize(2);
        assertThat(messages.get(0).content()).isEqualTo("嗓子有点干痛");
        assertThat(messages.get(0).replyType()).isNull();
        assertThat(messages.get(1).replyType()).isEqualTo("ANALYSIS");
        assertThat(messages.get(1).urgentNotice()).isEmpty();
        assertThat(messages.get(1).summaryCard()).isNotNull();
        assertThat(messages.get(1).summaryCard().urgentNotice()).isEmpty();

        consultService.deleteSession(101L, 702L);
        verify(consultSessionMapper).deleteById(702L);
    }

    @Test
    @DisplayName("开启授权但档案全空（或仅有姓名和 UNKNOWN 占位值）时不传摘要且不出 PROFILE 引用")
    void shouldOmitProfileSummaryWhenAuthorizedArchiveIsEmpty() {
        when(healthLibraryService.listOwnedDocsByIds(101L, List.of())).thenReturn(List.of());
        when(healthLibraryService.listOwnedConsultFilesByIds(101L, List.of())).thenReturn(List.of());
        when(healthProfileService.getHealthArchive(101L)).thenReturn(new HealthArchiveVO(
                new BasicInfoVO("张三", "UNKNOWN", "UNKNOWN", null, null, true),
                List.of(),
                List.of(),
                List.of()
        ));

        doAnswer(inv -> {
            ConsultSession session = inv.getArgument(0);
            session.setId(800L);
            return 1;
        }).when(consultSessionMapper).insert(any(ConsultSession.class));

        AtomicLong msgSeq = new AtomicLong(2000L);
        doAnswer(inv -> {
            ConsultMessage msg = inv.getArgument(0);
            msg.setId(msgSeq.incrementAndGet());
            return 1;
        }).when(consultMessageMapper).insert(any(ConsultMessage.class));

        ConsultReplyVO reply = consultService.ask(101L, new ConsultAskDTO(
                null,
                "GENERAL_QA",
                "请帮我综合分析最近容易疲劳是什么原因？",
                List.of(),
                List.of(),
                null,
                null
        ));

        ArgumentCaptor<AiConsultGatewayRequest> captor = ArgumentCaptor.forClass(AiConsultGatewayRequest.class);
        verify(gatewayClient).consult(captor.capture());
        assertThat(captor.getValue().profileSummary()).isNull();
        assertThat(reply.replyType()).isEqualTo("ANALYSIS");
        assertThat(reply.summaryCard().references())
                .extracting("sourceType")
                .doesNotContain("PROFILE");
    }

    @Test
    @DisplayName("开启授权且填有有效基础信息时透传归一化摘要并输出 PROFILE 引用")
    void shouldPassNormalizedProfileSummaryWhenBasicMetricsExist() {
        when(healthLibraryService.listOwnedDocsByIds(101L, List.of())).thenReturn(List.of());
        when(healthLibraryService.listOwnedConsultFilesByIds(101L, List.of())).thenReturn(List.of());
        when(healthProfileService.getHealthArchive(101L)).thenReturn(new HealthArchiveVO(
                new BasicInfoVO("李四", "FEMALE", "UNKNOWN", new BigDecimal("165.0"), null, true),
                List.of(),
                List.of(),
                List.of()
        ));

        doAnswer(inv -> {
            ConsultSession session = inv.getArgument(0);
            session.setId(801L);
            return 1;
        }).when(consultSessionMapper).insert(any(ConsultSession.class));

        AtomicLong msgSeq = new AtomicLong(2100L);
        doAnswer(inv -> {
            ConsultMessage msg = inv.getArgument(0);
            msg.setId(msgSeq.incrementAndGet());
            return 1;
        }).when(consultMessageMapper).insert(any(ConsultMessage.class));

        ConsultReplyVO reply = consultService.ask(101L, new ConsultAskDTO(
                null,
                "GENERAL_QA",
                "请结合我的档案分析日常作息和饮食有什么建议？",
                List.of(),
                List.of(),
                null,
                null
        ));

        ArgumentCaptor<AiConsultGatewayRequest> captor = ArgumentCaptor.forClass(AiConsultGatewayRequest.class);
        verify(gatewayClient).consult(captor.capture());
        AiConsultGatewayRequest.ProfileSummary summary = captor.getValue().profileSummary();
        assertThat(summary).isNotNull();
        assertThat(summary.gender()).isEqualTo("FEMALE");
        assertThat(summary.bloodType()).isEmpty();
        assertThat(summary.heightCm()).isEqualTo("165.0");
        assertThat(reply.replyType()).isEqualTo("ANALYSIS");
        assertThat(reply.summaryCard().references())
                .extracting("sourceType")
                .contains("PROFILE");
    }

    @Test
    @DisplayName("整段语音转写应完成内存校验并透传调用 ai-service 网关返回结果")
    void shouldInspectAndForwardVoiceTranscribeInMemory() {
        byte[] wav = new byte[44 + 32000];
        System.arraycopy("RIFF".getBytes(), 0, wav, 0, 4);
        wav[4] = (byte) ((wav.length - 8) & 0xFF);
        wav[5] = (byte) (((wav.length - 8) >> 8) & 0xFF);
        wav[6] = (byte) (((wav.length - 8) >> 16) & 0xFF);
        wav[7] = (byte) (((wav.length - 8) >> 24) & 0xFF);
        System.arraycopy("WAVEfmt ".getBytes(), 0, wav, 8, 8);
        wav[16] = 16;
        wav[20] = 1;
        wav[22] = 1;
        wav[24] = (byte) (16000 & 0xFF);
        wav[25] = (byte) ((16000 >> 8) & 0xFF);
        wav[28] = (byte) (32000 & 0xFF);
        wav[29] = (byte) ((32000 >> 8) & 0xFF);
        wav[32] = 2;
        wav[34] = 16;
        System.arraycopy("data".getBytes(), 0, wav, 36, 4);
        wav[40] = (byte) (32000 & 0xFF);
        wav[41] = (byte) ((32000 >> 8) & 0xFF);

        MockMultipartFile file = new MockMultipartFile("file", "query.wav", "audio/wav", wav);
        when(aiVoiceGatewayClient.transcribe(any(), eq("query.wav"), eq(1)))
                .thenReturn(new VoiceTranscribeVO("二甲双胍可以饭后服用吗？", 1, "mock", true));

        VoiceTranscribeVO result = consultService.transcribeVoice(101L, file, 1);

        assertThat(result.text()).contains("二甲双胍");
        assertThat(result.durationSec()).isEqualTo(1);
        assertThat(result.degraded()).isTrue();
    }

    @Test
    @DisplayName("发起问诊时应将健康资料提取文本与受控附件文件路径透传至 AI 网关")
    void shouldForwardDocOcrTextAndControlledFilePathsToAiGateway() {
        HealthDocVO docVO = new HealthDocVO(
                31L, "生化检验单", "LAB_REPORT", "检验报告",
                "2026-12-10", "空腹检查", "SUCCESS", "2026-12-10 09:00:00", List.of()
        );
        HealthFileVO fileVO = new HealthFileVO(
                91L, "visit.pdf", "pdf", "application/pdf", 2048L, "/api/app/library/files/91/download"
        );
        when(healthLibraryService.listOwnedDocsByIds(101L, List.of(31L))).thenReturn(List.of(docVO));
        when(healthLibraryService.listOwnedConsultFilesByIds(101L, List.of(91L))).thenReturn(List.of(fileVO));
        when(healthLibraryService.listOwnedDocContextsByIds(101L, List.of(31L))).thenReturn(List.of(
                new HealthLibraryService.OwnedDocConsultContext(
                        31L, "生化检验单", "检验报告", "2026-12-10", "空腹检查",
                        "空腹血糖 7.0 mmol/L（偏高）",
                        List.of(new HealthLibraryService.OwnedFileConsultContext(
                                15L, "biochem.png", "png", "/app/uploads/library/101/biochem.png", "image/png"
                        ))
                )
        ));
        when(healthLibraryService.listOwnedConsultFileContextsByIds(101L, List.of(91L))).thenReturn(List.of(
                new HealthLibraryService.OwnedFileConsultContext(
                        91L, "visit.pdf", "pdf", "/app/uploads/consult/101/visit.pdf", "application/pdf"
                )
        ));
        when(healthProfileService.getHealthArchive(101L)).thenReturn(null);

        doAnswer(inv -> {
            ConsultSession session = inv.getArgument(0);
            session.setId(900L);
            return 1;
        }).when(consultSessionMapper).insert(any(ConsultSession.class));

        AtomicLong msgSeq = new AtomicLong(3000L);
        doAnswer(inv -> {
            ConsultMessage msg = inv.getArgument(0);
            msg.setId(msgSeq.incrementAndGet());
            return 1;
        }).when(consultMessageMapper).insert(any(ConsultMessage.class));

        consultService.ask(101L, new ConsultAskDTO(
                null, "RECORD_ANALYSIS", "请结合报告解释血糖结果", List.of(31L), List.of(91L), null, null
        ));

        ArgumentCaptor<AiConsultGatewayRequest> captor = ArgumentCaptor.forClass(AiConsultGatewayRequest.class);
        verify(gatewayClient).consult(captor.capture());
        AiConsultGatewayRequest req = captor.getValue();
        assertThat(req.libraryDocs()).hasSize(1);
        assertThat(req.libraryDocs().get(0).ocrText()).contains("空腹血糖 7.0 mmol/L");
        assertThat(req.libraryDocs().get(0).files()).hasSize(1);
        assertThat(req.libraryDocs().get(0).files().get(0).filePath()).isEqualTo("/app/uploads/library/101/biochem.png");
        assertThat(req.uploadedFiles()).hasSize(1);
        assertThat(req.uploadedFiles().get(0).filePath()).isEqualTo("/app/uploads/consult/101/visit.pdf");
        assertThat(req.uploadedFiles().get(0).mimeType()).isEqualTo("application/pdf");
    }
}
