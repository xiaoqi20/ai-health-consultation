package com.aihealth.common.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import lombok.Data;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * BeanCopyUtil 属性拷贝工具单元测试
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
class BeanCopyUtilTest {

    @Data
    static class SourceBean {
        private Long id;
        private String title;
        private Integer count;
    }

    @Data
    static class TargetBean {
        private Long id;
        private String title;
        private Integer count;
        private String extra;
    }

    @Test
    @DisplayName("单对象拷贝与空源安全处理应正常工作")
    void shouldCopySingleObjectAndHandleNullSafely() {
        assertThat(BeanCopyUtil.copy(null, TargetBean::new)).isNull();

        SourceBean src = new SourceBean();
        src.setId(10L);
        src.setTitle("门诊病历");
        src.setCount(3);

        TargetBean target = BeanCopyUtil.copy(src, TargetBean::new);
        assertThat(target).isNotNull();
        assertThat(target.getId()).isEqualTo(10L);
        assertThat(target.getTitle()).isEqualTo("门诊病历");
        assertThat(target.getCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("增量拷贝非空属性时不得覆盖目标对象已有字段")
    void shouldCopyNonNullPropertiesWithoutOverwritingExistingFields() {
        SourceBean patch = new SourceBean();
        patch.setTitle("更新后的标题");
        patch.setId(null);
        patch.setCount(null);

        TargetBean target = new TargetBean();
        target.setId(100L);
        target.setTitle("原标题");
        target.setCount(5);
        target.setExtra("保留扩展字段");

        BeanCopyUtil.copyNonNullProperties(patch, target);

        assertThat(target.getId()).isEqualTo(100L);
        assertThat(target.getTitle()).isEqualTo("更新后的标题");
        assertThat(target.getCount()).isEqualTo(5);
        assertThat(target.getExtra()).isEqualTo("保留扩展字段");
    }

    @Test
    @DisplayName("列表批量拷贝应正确转换每个元素并处理空集合")
    void shouldCopyListSafely() {
        assertThat(BeanCopyUtil.copyList(List.of(), TargetBean::new)).isEmpty();

        SourceBean s1 = new SourceBean();
        s1.setId(1L);
        s1.setTitle("第一条");

        SourceBean s2 = new SourceBean();
        s2.setId(2L);
        s2.setTitle("第二条");

        List<TargetBean> result = BeanCopyUtil.copyList(List.of(s1, s2), TargetBean::new);
        assertThat(result).hasSize(2);
        assertThat(result).extracting(TargetBean::getTitle).containsExactly("第一条", "第二条");
    }
}
