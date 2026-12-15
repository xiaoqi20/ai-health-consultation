package com.aihealth.module.library.service;

import com.aihealth.common.result.PageVO;
import com.aihealth.module.auth.vo.LibraryTagSummaryVO;
import com.aihealth.module.library.dto.CreateHealthDocDTO;
import com.aihealth.module.library.vo.FileDownloadPayload;
import com.aihealth.module.library.vo.HealthDocDetailVO;
import com.aihealth.module.library.vo.HealthDocVO;
import com.aihealth.module.library.vo.HealthFileVO;
import java.util.List;
import org.springframework.web.multipart.MultipartFile;

/**
 * 患者端健康资料库业务接口
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
public interface HealthLibraryService {

    /**
     * 上传单个健康资料附件（PDF / JPG / PNG，最大 10MB）
     *
     * @param currentUserId 当前登录用户 ID
     * @param file          上传的文件流
     * @param originalName  可选客户端传入原始文件名
     * @return 上传成功的附件信息视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    HealthFileVO uploadFile(Long currentUserId, MultipartFile file, String originalName);

    /**
     * 新建健康资料记录并绑定已上传附件
     *
     * @param currentUserId 当前登录用户 ID
     * @param dto           新建资料请求参数
     * @return 创建后的健康资料视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    HealthDocVO createDoc(Long currentUserId, CreateHealthDocDTO dto);

    /**
     * 分页检索当前用户的健康资料列表
     *
     * @param currentUserId 当前登录用户 ID
     * @param keyword       可选关键词（匹配标题或备注）
     * @param docType       可选资料类型编码
     * @param recentMonths  可选近几个月过滤（如 6 表示近半年）
     * @param pageNum       页码（从 1 开始）
     * @param pageSize      每页条数（最大 50）
     * @return 分页资料列表
     * @author xiaoqi
     * @date 2026-12-01
     */
    PageVO<HealthDocVO> listDocs(
            Long currentUserId,
            String keyword,
            String docType,
            Integer recentMonths,
            int pageNum,
            int pageSize
    );

    /**
     * 查看指定健康资料详情（校验本人归属权）
     *
     * @param currentUserId 当前登录用户 ID
     * @param docId         资料 ID
     * @return 资料详情视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    HealthDocDetailVO getDocDetail(Long currentUserId, Long docId);

    /**
     * 删除指定健康资料及其关联附件（校验本人归属权）
     *
     * @param currentUserId 当前登录用户 ID
     * @param docId         资料 ID
     * @author xiaoqi
     * @date 2026-12-01
     */
    void deleteDoc(Long currentUserId, Long docId);

    /**
     * 鉴权读取并下载指定资料附件
     *
     * @param currentUserId 当前登录用户 ID
     * @param fileId        附件 ID
     * @return 文件流与响应头元数据
     * @author xiaoqi
     * @date 2026-12-01
     */
    FileDownloadPayload downloadFile(Long currentUserId, Long fileId);

    /**
     * 统计当前用户个人中心展示的健康资料分类计数
     *
     * @param currentUserId 当前登录用户 ID
     * @return 4 个主分类的统计标签列表
     * @author xiaoqi
     * @date 2026-12-01
     */
    List<LibraryTagSummaryVO> getUserLibraryTagSummary(Long currentUserId);

    /**
     * 上传 AI 问诊临时附件（PDF / JPG / PNG，最大 10MB）
     *
     * @param currentUserId 当前登录用户 ID
     * @param file          上传文件流
     * @param originalName  可选原始文件名
     * @return 附件信息视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    HealthFileVO uploadConsultTempFile(Long currentUserId, MultipartFile file, String originalName);

    /**
     * 删除未关联提问消息的 AI 问诊临时附件（校验本人归属权）
     *
     * @param currentUserId 当前登录用户 ID
     * @param fileId        附件 ID
     * @author xiaoqi
     * @date 2026-12-01
     */
    void deleteConsultTempFile(Long currentUserId, Long fileId);

    /**
     * 按 ID 列表批量校验并读取当前用户拥有的健康资料列表
     *
     * @param currentUserId 当前登录用户 ID
     * @param docIds        资料 ID 列表
     * @return 校验通过且按入参顺序排列的资料列表
     * @author xiaoqi
     * @date 2026-12-01
     */
    List<HealthDocVO> listOwnedDocsByIds(Long currentUserId, List<Long> docIds);

    /**
     * 按 ID 列表批量校验并读取当前用户拥有的 AI 问诊临时附件列表
     *
     * @param currentUserId 当前登录用户 ID
     * @param fileIds       附件 ID 列表
     * @return 校验通过且按入参顺序排列的附件列表
     * @author xiaoqi
     * @date 2026-12-01
     */
    List<HealthFileVO> listOwnedConsultFilesByIds(Long currentUserId, List<Long> fileIds);

    /**
     * 将已用于提问的 AI 问诊临时附件标记为已关联指定消息
     *
     * @param currentUserId 当前登录用户 ID
     * @param fileIds       附件 ID 列表
     * @param messageId     关联的用户提问消息 ID
     * @author xiaoqi
     * @date 2026-12-01
     */
    void markConsultFilesBound(Long currentUserId, List<Long> fileIds, Long messageId);

    /**
     * 手动触发重新解析指定健康资料并提取辅助文本（校验本人归属权）
     *
     * @param currentUserId 当前登录用户 ID
     * @param docId         健康资料 ID
     * @return 更新状态后的资料详情视图
     * @author xiaoqi
     * @date 2026-12-15
     */
    HealthDocDetailVO reparseDoc(Long currentUserId, Long docId);

    /**
     * 按资料 ID 列表批量校验归属权并返回供 AI 问诊使用的提取文本及附件本地路径上下文
     *
     * @param currentUserId 当前登录用户 ID
     * @param docIds        资料 ID 列表
     * @return 校验通过且含提取文本与受控文件路径的资料上下文列表
     * @author xiaoqi
     * @date 2026-12-15
     */
    default List<OwnedDocConsultContext> listOwnedDocContextsByIds(Long currentUserId, List<Long> docIds) {
        return List.of();
    }

    /**
     * 按临时附件 ID 列表批量校验归属权并返回供 AI 问诊使用的受控本地路径上下文
     *
     * @param currentUserId 当前登录用户 ID
     * @param fileIds       临时附件 ID 列表
     * @return 校验通过且含受控本地路径的附件上下文列表
     * @author xiaoqi
     * @date 2026-12-15
     */
    default List<OwnedFileConsultContext> listOwnedConsultFileContextsByIds(Long currentUserId, List<Long> fileIds) {
        return List.of();
    }

    /**
     * 供 AI 问诊内部传递的个人健康资料上下文
     *
     * @param docId        资料主键 ID
     * @param title        资料标题
     * @param docTypeLabel 资料类型中文名称
     * @param visitDate    就诊或检查日期
     * @param remark       用户补充说明
     * @param ocrText      已提取的辅助参考文本
     * @param files        关联附件受控路径列表
     * @author xiaoqi
     * @date 2026-12-15
     */
    record OwnedDocConsultContext(
            Long docId,
            String title,
            String docTypeLabel,
            String visitDate,
            String remark,
            String ocrText,
            List<OwnedFileConsultContext> files
    ) {
    }

    /**
     * 供 AI 问诊内部传递的附件文件受控路径上下文
     *
     * @param fileId   附件主键 ID
     * @param fileName 原始文件名
     * @param fileType 扩展名类型
     * @param filePath 本机受控目录下的规范化绝对路径
     * @param mimeType 真实媒体类型
     * @author xiaoqi
     * @date 2026-12-15
     */
    record OwnedFileConsultContext(
            Long fileId,
            String fileName,
            String fileType,
            String filePath,
            String mimeType
    ) {
    }
}
