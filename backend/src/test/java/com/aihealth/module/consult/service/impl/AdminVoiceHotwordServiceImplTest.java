package com.aihealth.module.consult.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.module.consult.client.AiVoiceGatewayClient;
import com.aihealth.module.consult.client.AiVoiceGatewayClient.HotwordPayload;
import com.aihealth.module.consult.client.AiVoiceGatewayClient.HotwordReloadResponse;
import com.aihealth.module.consult.client.AiVoiceGatewayClient.HotwordSyncResponse;
import com.aihealth.module.consult.dto.ImportVoiceHotwordDTO;
import com.aihealth.module.consult.dto.SaveVoiceHotwordDTO;
import com.aihealth.module.consult.entity.AiVoiceHotword;
import com.aihealth.module.consult.mapper.AiVoiceHotwordMapper;
import com.aihealth.module.consult.service.VoiceHotwordStateStore;
import com.aihealth.module.consult.vo.AdminVoiceHotwordVO;
import com.aihealth.module.consult.vo.VoiceHotwordImportVO;
import com.aihealth.module.consult.vo.VoiceHotwordSyncVO;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

/**
 * 管理端语音医疗热词服务单元测试（覆盖热词维护、批量导入、纠错词典推送与云端同步状态）
 *
 * @author xiaoqi
 * @date 2026-12-18
 */
@ExtendWith(MockitoExtension.class)
class AdminVoiceHotwordServiceImplTest {

    @Mock
    private AiVoiceHotwordMapper hotwordMapper;
    @Mock
    private AiVoiceGatewayClient voiceGatewayClient;
    @Mock
    private VoiceHotwordStateStore stateStore;

    private AdminVoiceHotwordServiceImpl service;

    /**
     * 初始化 MyBatis-Plus Lambda 缓存
     *
     * @author xiaoqi
     * @date 2026-12-18
     */
    @BeforeAll
    static void initMyBatisPlusLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, AiVoiceHotword.class);
    }

    @BeforeEach
    void setUp() {
        service = new AdminVoiceHotwordServiceImpl(
                hotwordMapper, voiceGatewayClient, stateStore, new ObjectMapper()
        );
    }

    @Test
    @DisplayName("新增热词应规范化误识变体并立即推送内存纠错词典")
    void shouldCreateHotwordAndReloadDictionary() {
        SaveVoiceHotwordDTO dto = new SaveVoiceHotwordDTO();
        dto.setTerm(" 二甲双胍 ");
        dto.setAliases(List.of(" 二甲双瓜 ", "二甲双瓜", "二甲双胍", ""));
        dto.setCategory("drug");
        dto.setWeight(5);
        when(hotwordMapper.selectCount(any())).thenReturn(0L);
        when(stateStore.getVocabularyId()).thenReturn("");
        when(voiceGatewayClient.reloadHotwords(anyList(), anyString()))
                .thenReturn(new HotwordReloadResponse(1, 1, null));

        AdminVoiceHotwordVO result = service.createHotword(1L, dto);

        ArgumentCaptor<AiVoiceHotword> captor = ArgumentCaptor.forClass(AiVoiceHotword.class);
        verify(hotwordMapper).insert(captor.capture());
        AiVoiceHotword saved = captor.getValue();
        assertThat(saved.getTerm()).isEqualTo("二甲双胍");
        assertThat(saved.getAliasesJson()).isEqualTo("[\"二甲双瓜\"]");
        assertThat(saved.getCategory()).isEqualTo("DRUG");
        assertThat(saved.getWeight()).isEqualTo(5);
        assertThat(saved.getStatus()).isEqualTo("ENABLED");
        assertThat(saved.getUpdatedBy()).isEqualTo(1L);
        assertThat(result.term()).isEqualTo("二甲双胍");
        assertThat(result.aliases()).containsExactly("二甲双瓜");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<HotwordPayload>> payloadCaptor = ArgumentCaptor.forClass(List.class);
        verify(voiceGatewayClient).reloadHotwords(payloadCaptor.capture(), eq(""));
        assertThat(payloadCaptor.getValue()).isEmpty();
    }

    @Test
    @DisplayName("新增重复标准术语应拒绝；非法分类与越界权重应抛出参数异常")
    void shouldRejectDuplicateTermAndInvalidEnums() {
        SaveVoiceHotwordDTO dto = new SaveVoiceHotwordDTO();
        dto.setTerm("二甲双胍");
        dto.setCategory("DRUG");
        when(hotwordMapper.selectCount(any())).thenReturn(1L);
        assertThatThrownBy(() -> service.createHotword(1L, dto))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("标准医学术语已存在");
        verify(hotwordMapper, never()).insert(any(AiVoiceHotword.class));

        SaveVoiceHotwordDTO badCategory = new SaveVoiceHotwordDTO();
        badCategory.setTerm("阿司匹林");
        badCategory.setCategory("UNKNOWN");
        assertThatThrownBy(() -> service.createHotword(1L, badCategory))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getCode())
                .isEqualTo(ErrorCode.BAD_REQUEST.getCode());

        SaveVoiceHotwordDTO badWeight = new SaveVoiceHotwordDTO();
        badWeight.setTerm("阿司匹林");
        badWeight.setCategory("DRUG");
        badWeight.setWeight(9);
        assertThatThrownBy(() -> service.createHotword(1L, badWeight))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("启停状态切换与删除应更新数据并推送最新纠错词典")
    void shouldUpdateStatusAndDeleteWithReload() {
        AiVoiceHotword entity = buildEntity(1L, "阿司匹林", "[\"阿斯匹林\"]", "ENABLED");
        when(hotwordMapper.selectById(1L)).thenReturn(entity);
        when(hotwordMapper.selectList(any())).thenReturn(List.of(entity));
        when(stateStore.getVocabularyId()).thenReturn("vocab-001");
        when(voiceGatewayClient.reloadHotwords(anyList(), eq("vocab-001")))
                .thenReturn(new HotwordReloadResponse(1, 1, "vocab-001"));

        AdminVoiceHotwordVO disabled = service.updateStatus(2L, 1L, "disabled");
        assertThat(disabled.status()).isEqualTo("DISABLED");
        assertThat(entity.getUpdatedBy()).isEqualTo(2L);
        verify(hotwordMapper).updateById(entity);

        service.deleteHotword(1L);
        verify(hotwordMapper).deleteById(1L);
        verify(voiceGatewayClient, org.mockito.Mockito.times(2)).reloadHotwords(anyList(), eq("vocab-001"));
    }

    @Test
    @DisplayName("批量导入应按标准术语存在则更新、不存在则新增并返回统计")
    void shouldImportHotwordsAsUpsert() {
        SaveVoiceHotwordDTO createItem = new SaveVoiceHotwordDTO();
        createItem.setTerm("硝苯地平");
        createItem.setAliases(List.of("硝笨地平"));
        createItem.setCategory("DRUG");
        createItem.setWeight(5);
        SaveVoiceHotwordDTO updateItem = new SaveVoiceHotwordDTO();
        updateItem.setTerm("阿司匹林");
        updateItem.setAliases(List.of("阿斯匹林"));
        updateItem.setCategory("DRUG");
        updateItem.setStatus("DISABLED");
        ImportVoiceHotwordDTO importDTO = new ImportVoiceHotwordDTO();
        importDTO.setItems(List.of(createItem, updateItem));

        AiVoiceHotword existing = buildEntity(2L, "阿司匹林", "[]", "ENABLED");
        when(hotwordMapper.selectOne(any())).thenReturn(null, existing);
        when(hotwordMapper.selectList(any())).thenReturn(List.of());
        when(stateStore.getVocabularyId()).thenReturn("");

        VoiceHotwordImportVO result = service.importHotwords(1L, importDTO);

        assertThat(result.created()).isEqualTo(1);
        assertThat(result.updated()).isEqualTo(1);
        assertThat(result.total()).isEqualTo(2);
        verify(hotwordMapper).insert(any(AiVoiceHotword.class));
        verify(hotwordMapper).updateById(existing);
        assertThat(existing.getStatus()).isEqualTo("DISABLED");
        verify(voiceGatewayClient).reloadHotwords(anyList(), eq(""));
    }

    @Test
    @DisplayName("云端热词同步成功应持久化热词表标识，异常时应显式返回未同步状态")
    void shouldSyncCloudVocabularyAndPersistState() {
        AiVoiceHotword entity = buildEntity(1L, "二甲双胍", "[\"二甲双瓜\"]", "ENABLED");
        when(hotwordMapper.selectList(any())).thenReturn(List.of(entity));
        when(stateStore.getVocabularyId()).thenReturn("vocab-old");
        when(stateStore.getLastSyncAt()).thenReturn("");
        when(voiceGatewayClient.syncHotwords(anyList(), eq("vocab-old")))
                .thenReturn(new HotwordSyncResponse(true, "vocab-aihealth-001", "dashscope", "已同步 1 个医疗热词", 1, false));

        VoiceHotwordSyncVO synced = service.syncCloudVocabulary();
        assertThat(synced.synced()).isTrue();
        assertThat(synced.vocabularyId()).isEqualTo("vocab-aihealth-001");
        assertThat(synced.degraded()).isFalse();
        assertThat(synced.enabledCount()).isEqualTo(1);
        assertThat(synced.lastSyncAt()).isNotBlank();
        verify(stateStore).saveSyncState(eq("vocab-aihealth-001"), anyString());

        when(stateStore.getVocabularyId()).thenReturn("vocab-aihealth-001");
        when(stateStore.getLastSyncAt()).thenReturn("2026-12-18 10:00:00");
        when(voiceGatewayClient.syncHotwords(anyList(), eq("vocab-aihealth-001")))
                .thenThrow(new BusinessException(ErrorCode.INTERNAL_ERROR, "语音热词同步服务暂不可用"));

        VoiceHotwordSyncVO failed = service.syncCloudVocabulary();
        assertThat(failed.synced()).isFalse();
        assertThat(failed.degraded()).isTrue();
        assertThat(failed.vocabularyId()).isEqualTo("vocab-aihealth-001");
        assertThat(failed.message()).contains("暂不可用");
    }

    @Test
    @DisplayName("刷新纠错词典失败时仅记录告警不抛出异常；分页查询应反序列化误识变体")
    @SuppressWarnings("unchecked")
    void shouldDegradeReloadFailureAndPageHotwords() {
        AiVoiceHotword entity = buildEntity(1L, "二甲双胍", "[\"二甲双瓜\",\"二甲双刮\"]", "ENABLED");
        Page<AiVoiceHotword> page = new Page<>(1, 10);
        page.setRecords(List.of(entity));
        page.setTotal(1);
        when(hotwordMapper.selectPage(any(Page.class), any(Wrapper.class))).thenReturn(page);

        var pageResult = service.pageHotwords("二甲", "DRUG", "ENABLED", 1, 10);
        assertThat(pageResult.total()).isEqualTo(1);
        assertThat(pageResult.list()).hasSize(1);
        assertThat(pageResult.list().get(0).aliases()).containsExactly("二甲双瓜", "二甲双刮");

        when(hotwordMapper.selectList(any())).thenReturn(List.of(entity));
        when(voiceGatewayClient.reloadHotwords(anyList(), any())).thenThrow(new RuntimeException("ai-service down"));
        service.refreshCorrectionDictionary();
    }

    private AiVoiceHotword buildEntity(Long id, String term, String aliasesJson, String status) {
        LocalDateTime now = LocalDateTime.of(2026, 12, 18, 10, 0, 0);
        return AiVoiceHotword.builder()
                .id(id)
                .term(term)
                .aliasesJson(aliasesJson)
                .category("DRUG")
                .weight(5)
                .status(status)
                .updatedBy(1L)
                .createdAt(now)
                .updatedAt(now)
                .build();
    }
}
