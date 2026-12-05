<script setup lang="ts">
/**
 * 健康预警触发条件结构化展示组件：
 * - 单条件展示为不可折行的轻量胶囊（指标名 + 高亮操作符 + 等宽数值 + 次级单位）
 * - 多条件展示为「左侧逻辑徽章 + 连接括弧 + 右侧竖排对齐胶囊」树形布局
 */
import { computed } from 'vue';
import {
  parseWarningCondition,
  type WarningConditionExpr,
  type WarningMetricType,
} from '/@/constants/business/warning-rule-const';

const props = defineProps<{
  /** 监测指标类型 */
  metricType: WarningMetricType;
  /** 结构化阈值条件表达式 */
  conditionExpr: WarningConditionExpr;
}>();

/** 解析后的子句集合与组合逻辑 */
const parsedCondition = computed(() => parseWarningCondition(props.metricType, props.conditionExpr));

/** 多条件逻辑徽章的文案与提示映射 */
const logicMeta = computed(() => {
  if (parsedCondition.value.logic === 'AND') {
    return {
      text: '且',
      className: 'is-and',
      tooltip: '需同时满足以下全部条件才触发预警',
    };
  }
  return {
    text: '或',
    className: 'is-or',
    tooltip: '满足以下任一条件即触发预警',
  };
});
</script>

<template>
  <!-- 状态一：空条件占位 -->
  <span v-if="parsedCondition.clauses.length === 0" class="condition-empty">暂未配置数值阈值</span>

  <!-- 状态二：单条件轻量胶囊 -->
  <div v-else-if="parsedCondition.clauses.length === 1" class="condition-single">
    <div class="condition-chip">
      <span class="chip-label">{{ parsedCondition.clauses[0].label }}</span>
      <span class="chip-op">{{ parsedCondition.clauses[0].operatorSymbol }}</span>
      <span class="chip-value">{{ parsedCondition.clauses[0].valueText }}</span>
      <span
        class="chip-unit"
        :class="{ 'is-tight': parsedCondition.clauses[0].unit === '%' }"
      >{{ parsedCondition.clauses[0].unit }}</span>
    </div>
  </div>

  <!-- 状态三：多条件逻辑树布局（左侧逻辑徽章 + 括弧 + 右侧对齐胶囊） -->
  <div v-else class="condition-group">
    <div class="logic-node">
      <a-tooltip :title="logicMeta.tooltip" placement="top">
        <span class="logic-badge" :class="logicMeta.className">{{ logicMeta.text }}</span>
      </a-tooltip>
      <span class="logic-stem" aria-hidden="true" />
    </div>

    <div class="clause-stack">
      <div
        v-for="(clause, index) in parsedCondition.clauses"
        :key="`${clause.label}-${index}`"
        class="clause-item"
      >
        <div class="condition-chip is-grouped">
          <span class="chip-label">{{ clause.label }}</span>
          <span class="chip-op">{{ clause.operatorSymbol }}</span>
          <span class="chip-value">{{ clause.valueText }}</span>
          <span
            class="chip-unit"
            :class="{ 'is-tight': clause.unit === '%' }"
          >{{ clause.unit }}</span>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped lang="less">
.condition-empty {
  color: #94a3b8;
  font-size: 12.5px;
  font-style: italic;
}

.condition-single {
  display: inline-flex;
  align-items: center;
}

.condition-chip {
  display: inline-flex;
  align-items: baseline;
  white-space: nowrap;
  padding: 3px 10px;
  background-color: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 6px;
  line-height: 1.45;

  &.is-grouped {
    width: 100%;

    .chip-label {
      min-width: 44px;
    }
  }
}

.chip-label {
  font-size: 12px;
  font-weight: 500;
  color: #64748b;
  margin-right: 6px;
}

.chip-op {
  font-size: 13px;
  font-weight: 600;
  color: #1677ff;
  margin-right: 4px;
}

.chip-value {
  font-size: 13px;
  font-weight: 600;
  color: #0f172a;
  font-variant-numeric: tabular-nums;
}

.chip-unit {
  font-size: 11.5px;
  color: #94a3b8;
  margin-left: 2px;

  &.is-tight {
    margin-left: 0;
  }
}

.condition-group {
  display: inline-flex;
  align-items: center;
}

.logic-node {
  display: inline-flex;
  align-items: center;
  flex-shrink: 0;
}

.logic-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border-radius: 6px;
  font-size: 12px;
  font-weight: 600;
  line-height: 1;
  cursor: help;
  user-select: none;

  &.is-or {
    background-color: #fff7e6;
    border: 1px solid #ffd591;
    color: #d46b08;
  }

  &.is-and {
    background-color: #e6f4ff;
    border: 1px solid #91caff;
    color: #0958d9;
  }
}

.logic-stem {
  display: inline-block;
  width: 7px;
  height: 1px;
  background-color: #cbd5e1;
}

.clause-stack {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.clause-item {
  position: relative;
  display: flex;
  align-items: center;
  padding-left: 8px;

  /* 左侧接入胶囊的 8px 横线 */
  &::before {
    content: '';
    position: absolute;
    left: 0;
    top: 50%;
    width: 8px;
    height: 1px;
    background-color: #cbd5e1;
  }

  /* 中间项覆盖全高与行间空隙的竖线（若有 3 项及以上也兼容） */
  &::after {
    content: '';
    position: absolute;
    left: 0;
    top: -3px;
    bottom: -3px;
    width: 1px;
    background-color: #cbd5e1;
  }

  &:first-child::after {
    top: 50%;
    bottom: -3px;
  }

  &:last-child::after {
    top: -3px;
    bottom: 50%;
  }

  &:only-child::after {
    display: none;
  }
}
</style>
