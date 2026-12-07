package com.aihealth.module.consult.service;

import com.aihealth.common.result.PageVO;
import com.aihealth.module.consult.dto.ConsultAskDTO;
import com.aihealth.module.consult.vo.ConsultHomeVO;
import com.aihealth.module.consult.vo.ConsultMessageVO;
import com.aihealth.module.consult.vo.ConsultReplyVO;
import com.aihealth.module.consult.vo.ConsultSessionVO;
import com.aihealth.module.consult.vo.VoiceTranscribeVO;
import com.aihealth.module.library.vo.HealthFileVO;
import java.util.List;
import org.springframework.web.multipart.MultipartFile;

/**
 * 患者端 AI 健康问诊核心业务接口
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
public interface ConsultService {

    /**
     * 获取问一问首页推荐提问、每日药物小常识与档案读取授权状态
     *
     * @param currentUserId 当前登录用户 ID
     * @return 首页初始化视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    ConsultHomeVO getHome(Long currentUserId);

    /**
     * 上传问一问临时附件（PDF / JPG / PNG，最大 10MB）
     *
     * @param currentUserId 当前登录用户 ID
     * @param file          上传文件流
     * @param originalName  可选原始文件名
     * @return 附件元数据视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    HealthFileVO uploadTempFile(Long currentUserId, MultipartFile file, String originalName);

    /**
     * 清理未发送的问一问临时附件
     *
     * @param currentUserId 当前登录用户 ID
     * @param fileId        临时附件 ID
     * @author xiaoqi
     * @date 2026-12-01
     */
    void deleteTempFile(Long currentUserId, Long fileId);

    /**
     * 发起 AI 健康提问或症状/病历分析（同步返回并持久化对话消息）
     *
     * @param currentUserId 当前登录用户 ID
     * @param dto           提问请求参数
     * @return 结构化健康参考答复
     * @author xiaoqi
     * @date 2026-12-01
     */
    ConsultReplyVO ask(Long currentUserId, ConsultAskDTO dto);

    /**
     * 分页查询当前用户的历史问诊会话列表
     *
     * @param currentUserId 当前登录用户 ID
     * @param pageNum       页码（从 1 开始）
     * @param pageSize      每页条数（最大 50）
     * @return 分页会话列表
     * @author xiaoqi
     * @date 2026-12-01
     */
    PageVO<ConsultSessionVO> listSessions(Long currentUserId, int pageNum, int pageSize);

    /**
     * 获取指定会话的历史消息明细（强校验归属权）
     *
     * @param currentUserId 当前登录用户 ID
     * @param sessionId     问诊会话 ID
     * @return 按时间升序排列的消息列表
     * @author xiaoqi
     * @date 2026-12-01
     */
    List<ConsultMessageVO> listSessionMessages(Long currentUserId, Long sessionId);

    /**
     * 逻辑删除当前用户的指定问诊会话（强校验归属权）
     *
     * @param currentUserId 当前登录用户 ID
     * @param sessionId     问诊会话 ID
     * @author xiaoqi
     * @date 2026-12-01
     */
    void deleteSession(Long currentUserId, Long sessionId);

    /**
     * AI 问诊语音整段转写兜底接口（仅内存读取转发，严禁落盘与输出原文日志）
     *
     * @param currentUserId 当前登录用户 ID
     * @param file          上传的音频文件流
     * @param durationSec   客户端提示时长（仅作参考，以音频头真实解析为准）
     * @return 语音转写结构化结果
     * @author xiaoqi
     * @date 2026-12-07
     */
    VoiceTranscribeVO transcribeVoice(Long currentUserId, MultipartFile file, Integer durationSec);
}
