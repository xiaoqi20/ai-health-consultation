package com.aihealth.common.util;

import java.beans.FeatureDescriptor;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeanWrapperImpl;

/**
 * 通用 Bean 属性拷贝工具类（基于 Spring 自带 BeanUtils 封装，无需额外引入第三方包）
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
public final class BeanCopyUtil {

    private BeanCopyUtil() {
    }

    /**
     * 创建新对象并拷贝同名同类型属性（适合 DTO 转 Entity 或 Entity 转普通 VO）
     *
     * @param source         源对象（为 null 时直接返回 null）
     * @param targetSupplier 目标对象构造器，例如 UserEntity::new
     * @param <T>            目标对象类型
     * @return 拷贝好属性的新对象
     * @author xiaoqi
     * @date 2026-12-01
     */
    public static <T> T copy(Object source, Supplier<T> targetSupplier) {
        if (source == null || targetSupplier == null) {
            return null;
        }
        T target = targetSupplier.get();
        BeanUtils.copyProperties(source, target);
        return target;
    }

    /**
     * 把源对象的属性拷贝到已有的目标对象中
     *
     * @param source 源对象
     * @param target 已存在的目标对象
     * @param <T>    目标对象类型
     * @return 拷贝后的目标对象
     * @author xiaoqi
     * @date 2026-12-01
     */
    public static <T> T copyProperties(Object source, T target) {
        if (source == null || target == null) {
            return target;
        }
        BeanUtils.copyProperties(source, target);
        return target;
    }

    /**
     * 只拷贝源对象中非 null 的属性（适合“部分字段更新”，避免空字段把原值覆盖成 null）
     *
     * @param source 源对象（例如只传了部分修改字段的 DTO）
     * @param target 需要更新的目标对象
     * @param <T>    目标对象类型
     * @return 更新后的目标对象
     * @author xiaoqi
     * @date 2026-12-01
     */
    public static <T> T copyNonNullProperties(Object source, T target) {
        if (source == null || target == null) {
            return target;
        }
        String[] nullPropertyNames = getNullPropertyNames(source);
        BeanUtils.copyProperties(source, target, nullPropertyNames);
        return target;
    }

    /**
     * 批量把源列表中的每个元素拷贝成目标类型列表
     *
     * @param sourceList     源对象列表
     * @param targetSupplier 目标对象构造器
     * @param <S>            源元素类型
     * @param <T>            目标元素类型
     * @return 拷贝后的新列表（源列表为空时返回空列表）
     * @author xiaoqi
     * @date 2026-12-01
     */
    public static <S, T> List<T> copyList(List<S> sourceList, Supplier<T> targetSupplier) {
        if (sourceList == null || sourceList.isEmpty() || targetSupplier == null) {
            return List.of();
        }
        return sourceList.stream()
                .map(item -> copy(item, targetSupplier))
                .toList();
    }

    /**
     * 找出源对象中值为 null 的属性名，用于拷贝时跳过这些字段
     */
    private static String[] getNullPropertyNames(Object source) {
        BeanWrapper wrapper = new BeanWrapperImpl(source);
        return Arrays.stream(wrapper.getPropertyDescriptors())
                .map(FeatureDescriptor::getName)
                .filter(name -> !"class".equals(name))
                .filter(name -> wrapper.getPropertyValue(name) == null)
                .toArray(String[]::new);
    }
}
