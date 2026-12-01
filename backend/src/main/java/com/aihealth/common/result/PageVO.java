package com.aihealth.common.result;

import java.util.List;

/**
 * 通用分页返回结构
 *
 * @param list     当前页的数据列表
 * @param total    总条数
 * @param pageNum  当前是第几页（从 1 开始）
 * @param pageSize 每页显示多少条
 * @param <T>      列表里每条数据的类型
 * @author xiaoqi
 * @date 2026-11-30
 */
public record PageVO<T>(List<T> list, long total, long pageNum, long pageSize) {
}
