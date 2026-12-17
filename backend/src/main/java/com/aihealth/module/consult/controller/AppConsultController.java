package com.aihealth.module.consult.controller;

import com.aihealth.common.result.PageVO;
import com.aihealth.common.result.Result;
import com.aihealth.module.consult.dto.ConsultAskDTO;
import com.aihealth.module.consult.dto.ConsultCancelDTO;
import com.aihealth.module.consult.service.ConsultService;
import com.aihealth.module.consult.service.ConsultStreamService;
import com.aihealth.module.consult.service.ConsultStreamSink;
import com.aihealth.module.consult.service.SseEmitterStreamSink;
import com.aihealth.module.consult.vo.ConsultCancelVO;
import com.aihealth.module.consult.vo.ConsultHomeVO;
import com.aihealth.module.consult.vo.ConsultMessageVO;
import com.aihealth.module.consult.vo.ConsultReplyVO;
import com.aihealth.module.consult.vo.ConsultSessionVO;
import com.aihealth.module.consult.vo.VoiceTranscribeVO;
import com.aihealth.module.library.vo.HealthFileVO;
import com.aihealth.security.SecurityUserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.ObjectMapper;

/**
 * 患者端 AI 健康问一问接口控制器（/api/app/consult/**，全接口强制归属权隔离）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Tag(name = "05. 患者端-AI健康问一问")
@RestController
@RequestMapping("/api/app/consult")
public class AppConsultController {

    /** 流式问诊连接兜底超时（毫秒），业务总预算由服务端看门狗控制 */
    private static final long STREAM_EMITTER_TIMEOUT_MS = 190_000L;

    private final ConsultService consultService;
    private final ConsultStreamService consultStreamService;
    private final ObjectMapper objectMapper;

    public AppConsultController(
            ConsultService consultService,
            ConsultStreamService consultStreamService,
            ObjectMapper objectMapper
    ) {
        this.consultService = consultService;
        this.consultStreamService = consultStreamService;
        this.objectMapper = objectMapper;
    }

    /**
     * 获取问一问首页推荐提问、每日药物小常识与档案读取授权状态
     *
     * @return 首页初始化视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Operation(summary = "获取问一问首页信息", description = "需 ROLE_USER 鉴权；返回每日药物小常识、推荐提问及档案读取授权态")
    @GetMapping("/home")
    public Result<ConsultHomeVO> getHome() {
        Long userId = SecurityUserContext.getCurrentUserId();
        return Result.ok(consultService.getHome(userId));
    }

    /**
     * 上传问一问临时附件（PDF / JPG / PNG，最大 10MB）
     *
     * @param file         multipart 文件流
     * @param originalName 可选原始文件名
     * @return 附件信息视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Operation(summary = "上传问一问临时附件", description = "需 ROLE_USER 鉴权；校验魔数头，仅支持 PDF/JPG/PNG 且 <= 10MB")
    @PostMapping(value = "/files/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<HealthFileVO> uploadTempFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "originalName", required = false) String originalName
    ) {
        Long userId = SecurityUserContext.getCurrentUserId();
        return Result.ok(consultService.uploadTempFile(userId, file, originalName));
    }

    /**
     * 删除未发送的问一问临时附件
     *
     * @param fileId 临时附件 ID
     * @return 空成功响应
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Operation(summary = "清理未发送的问诊临时附件", description = "需 ROLE_USER 鉴权；仅允许删除本人未关联提问消息的临时附件")
    @DeleteMapping("/files/{fileId}")
    public Result<Void> deleteTempFile(
            @PathVariable @Positive(message = "附件 ID 必须为正整数") Long fileId
    ) {
        Long userId = SecurityUserContext.getCurrentUserId();
        consultService.deleteTempFile(userId, fileId);
        return Result.ok();
    }

    /**
     * 发起 AI 健康提问或症状/病历分析（同步返回）
     *
     * @param dto 提问文本与关联资料/附件 ID
     * @return AI 健康参考回复及结构化分析卡片
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Operation(summary = "发起 AI 健康提问", description = "需 ROLE_USER 鉴权；支持多轮会话追问及关联本人健康资料库/临时附件")
    @PostMapping("/ask")
    public Result<ConsultReplyVO> ask(@Valid @RequestBody ConsultAskDTO dto) {
        Long userId = SecurityUserContext.getCurrentUserId();
        return Result.ok(consultService.ask(userId, dto));
    }

    /**
     * 发起 AI 健康提问（SSE 流式返回）
     *
     * @param dto 提问文本、请求标识与关联资料/附件 ID
     * @return SSE 事件流（meta / stage / delta / done / error）
     * @author xiaoqi
     * @date 2026-12-16
     */
    @Operation(summary = "发起 AI 健康提问（流式）", description = "需 ROLE_USER 鉴权；建流前校验失败返回统一 JSON 错误，建流后仅发送 SSE 事件")
    @PostMapping("/ask/stream")
    public SseEmitter askStream(@Valid @RequestBody ConsultAskDTO dto, HttpServletResponse response) {
        Long userId = SecurityUserContext.getCurrentUserId();
        response.setHeader("Cache-Control", "no-cache, no-store, no-transform");
        response.setHeader("X-Accel-Buffering", "no");
        SseEmitter emitter = new SseEmitter(STREAM_EMITTER_TIMEOUT_MS);
        ConsultStreamSink sink = new SseEmitterStreamSink(emitter, objectMapper);
        consultStreamService.startStream(userId, dto, sink);
        return emitter;
    }

    /**
     * 停止本人正在生成的回答（已完成时保留回复，不删除）
     *
     * @param dto 客户端请求标识
     * @return 停止后的请求终态
     * @author xiaoqi
     * @date 2026-12-16
     */
    @Operation(summary = "停止生成 AI 回答", description = "需 ROLE_USER 鉴权；仅允许取消本人请求，重复取消安全")
    @PostMapping("/ask/cancel")
    public Result<ConsultCancelVO> cancel(@Valid @RequestBody ConsultCancelDTO dto) {
        Long userId = SecurityUserContext.getCurrentUserId();
        return Result.ok(consultStreamService.cancel(userId, dto));
    }

    /**
     * 分页查询历史问诊会话列表
     *
     * @param pageNum  页码，默认 1
     * @param pageSize 每页条数，默认 20
     * @return 分页会话结果
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Operation(summary = "查询历史问诊会话列表", description = "需 ROLE_USER 鉴权；仅返回本人未删除的历史会话")
    @GetMapping("/sessions")
    public Result<PageVO<ConsultSessionVO>> listSessions(
            @RequestParam(value = "pageNum", defaultValue = "1") int pageNum,
            @RequestParam(value = "pageSize", defaultValue = "20") int pageSize
    ) {
        Long userId = SecurityUserContext.getCurrentUserId();
        return Result.ok(consultService.listSessions(userId, pageNum, pageSize));
    }

    /**
     * 获取指定问诊会话的历史消息明细
     *
     * @param sessionId 会话 ID
     * @return 按时间升序排列的消息列表
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Operation(summary = "获取会话历史消息", description = "需 ROLE_USER 鉴权；强校验会话本人归属权")
    @GetMapping("/sessions/{sessionId}/messages")
    public Result<List<ConsultMessageVO>> listSessionMessages(
            @PathVariable @Positive(message = "会话 ID 必须为正整数") Long sessionId
    ) {
        Long userId = SecurityUserContext.getCurrentUserId();
        return Result.ok(consultService.listSessionMessages(userId, sessionId));
    }

    /**
     * 删除指定问诊会话
     *
     * @param sessionId 会话 ID
     * @return 空成功响应
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Operation(summary = "删除问诊会话", description = "需 ROLE_USER 鉴权；强校验会话本人归属权")
    @DeleteMapping("/sessions/{sessionId}")
    public Result<Void> deleteSession(
            @PathVariable @Positive(message = "会话 ID 必须为正整数") Long sessionId
    ) {
        Long userId = SecurityUserContext.getCurrentUserId();
        consultService.deleteSession(userId, sessionId);
        return Result.ok();
    }

    /**
     * AI 问诊语音整段转写兜底接口（音频全程内存直转，不落盘，单用户每分钟限流 10 次）
     *
     * @param file        音频文件（wav/mp3/m4a/aac/webm，<= 5MB）
     * @param durationSec 客户端提示时长（仅作参考，以音频头真实解析为准）
     * @return 语音转写结构化结果
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Operation(summary = "AI 问诊语音整段转文字", description = "需 ROLE_USER 鉴权；流式识别不可用时的整段兜底转写，音频不超过 5MB 且真实时长不超过 60 秒")
    @PostMapping(value = "/voice/transcribe", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<VoiceTranscribeVO> transcribeVoice(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "durationSec", required = false) Integer durationSec
    ) {
        Long userId = SecurityUserContext.getCurrentUserId();
        return Result.ok(consultService.transcribeVoice(userId, file, durationSec));
    }
}
