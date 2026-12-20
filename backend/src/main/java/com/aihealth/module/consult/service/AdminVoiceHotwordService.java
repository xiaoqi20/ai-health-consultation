package com.aihealth.module.consult.service;

import com.aihealth.common.result.PageVO;
import com.aihealth.module.consult.dto.ImportVoiceHotwordDTO;
import com.aihealth.module.consult.dto.SaveVoiceHotwordDTO;
import com.aihealth.module.consult.vo.AdminVoiceHotwordVO;
import com.aihealth.module.consult.vo.VoiceHotwordImportVO;
import com.aihealth.module.consult.vo.VoiceHotwordSyncStateVO;
import com.aihealth.module.consult.vo.VoiceHotwordSyncVO;

/**
 * 管理端语音医疗热词管理服务接口
 *
 * @author xiaoqi
 * @date 2026-12-18
 */
public interface AdminVoiceHotwordService {

    /**
     * 分页查询语音医疗热词列表
     *
     * @param keyword  可选关键词（匹配标准术语或误识变体）
     * @param category 可选医学分类编码
     * @param status   可选启停状态编码
     * @param pageNum  当前页码
     * @param pageSize 每页条数
     * @return 热词分页结果
     * @author xiaoqi
     * @date 2026-12-18
     */
    PageVO<AdminVoiceHotwordVO> pageHotwords(
            String keyword,
            String category,
            String status,
            int pageNum,
            int pageSize
    );

    /**
     * 新增语音医疗热词
     *
     * @param adminId 当前管理员 ID
     * @param dto     新增热词参数载荷
     * @return 新建后的热词视图
     * @author xiaoqi
     * @date 2026-12-18
     */
    AdminVoiceHotwordVO createHotword(Long adminId, SaveVoiceHotwordDTO dto);

    /**
     * 编辑指定语音医疗热词
     *
     * @param adminId 当前管理员 ID
     * @param id      热词主键 ID
     * @param dto     编辑热词参数载荷
     * @return 更新后的热词视图
     * @author xiaoqi
     * @date 2026-12-18
     */
    AdminVoiceHotwordVO updateHotword(Long adminId, Long id, SaveVoiceHotwordDTO dto);

    /**
     * 切换指定语音医疗热词启停状态
     *
     * @param adminId 当前管理员 ID
     * @param id      热词主键 ID
     * @param status  目标启停状态编码
     * @return 更新后的热词视图
     * @author xiaoqi
     * @date 2026-12-18
     */
    AdminVoiceHotwordVO updateStatus(Long adminId, Long id, String status);

    /**
     * 删除指定语音医疗热词
     *
     * @param id 热词主键 ID
     * @author xiaoqi
     * @date 2026-12-18
     */
    void deleteHotword(Long id);

    /**
     * 批量导入语音医疗热词（按标准术语存在则更新、不存在则新增）
     *
     * @param adminId 当前管理员 ID
     * @param dto     批量导入参数载荷
     * @return 导入结果统计
     * @author xiaoqi
     * @date 2026-12-18
     */
    VoiceHotwordImportVO importHotwords(Long adminId, ImportVoiceHotwordDTO dto);

    /**
     * 将当前已启用热词同步至百炼云端热词表并持久化云端热词表标识
     *
     * @return 云端热词表同步结果
     * @author xiaoqi
     * @date 2026-12-18
     */
    VoiceHotwordSyncVO syncCloudVocabulary();

    /**
     * 查询当前云端热词表同步状态
     *
     * @return 云端同步状态视图
     * @author xiaoqi
     * @date 2026-12-18
     */
    VoiceHotwordSyncStateVO getSyncState();

    /**
     * 推送当前已启用热词全量刷新 ai-service 内存纠错词典（失败时记录告警不阻断主流程）
     *
     * @author xiaoqi
     * @date 2026-12-18
     */
    void refreshCorrectionDictionary();
}
