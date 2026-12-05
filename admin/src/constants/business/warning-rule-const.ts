/**
 * 健康预警规则枚举常量、阈值表达式模型与自然语言格式化工具
 */
import type { SelectOptionItem, StatusMeta } from './knowledge-const';

/** 监测指标类型 */
export type WarningMetricType = 'BLOOD_PRESSURE' | 'HEART_RATE' | 'BLOOD_GLUCOSE' | 'BLOOD_OXYGEN';

/** 风险级别 */
export type WarningRiskLevel = 'LOW' | 'MEDIUM' | 'HIGH';

/** 规则启停状态 */
export type EnableStatus = 'ENABLED' | 'DISABLED';

/** 条件操作符标识 */
export type ThresholdOperatorKey = 'gte' | 'gt' | 'lte' | 'lt';

/** 组合逻辑关系 */
export type ConditionLogic = 'AND' | 'OR';

/** 结构化阈值条件表达式（与后端 conditionExpr JSON 对齐） */
export interface WarningConditionExpr {
  /** 主值大于等于 */
  primaryGte?: number;
  /** 主值大于 */
  primaryGt?: number;
  /** 主值小于等于 */
  primaryLte?: number;
  /** 主值小于 */
  primaryLt?: number;
  /** 副值大于等于 */
  secondaryGte?: number;
  /** 副值大于 */
  secondaryGt?: number;
  /** 副值小于等于 */
  secondaryLte?: number;
  /** 副值小于 */
  secondaryLt?: number;
  /** 组合逻辑 */
  logic?: ConditionLogic;
}

/** 指标元数据定义 */
export interface MetricFieldMeta {
  /** 中文指标名 */
  label: string;
  /** 主值名称 */
  primaryLabel: string;
  /** 主值单位 */
  unit: string;
  /** 是否包含副值（如舒张压） */
  hasSecondary: boolean;
  /** 副值名称 */
  secondaryLabel?: string;
}

/** 监测指标字典 */
export const WARNING_METRIC_META: Record<WarningMetricType, MetricFieldMeta> = {
  BLOOD_PRESSURE: {
    label: '血压',
    primaryLabel: '收缩压',
    secondaryLabel: '舒张压',
    unit: 'mmHg',
    hasSecondary: true,
  },
  HEART_RATE: {
    label: '心率',
    primaryLabel: '静息心率',
    unit: '次/分',
    hasSecondary: false,
  },
  BLOOD_GLUCOSE: {
    label: '血糖',
    primaryLabel: '血糖值',
    unit: 'mmol/L',
    hasSecondary: false,
  },
  BLOOD_OXYGEN: {
    label: '血氧饱和度',
    primaryLabel: '血氧饱和度',
    unit: '%',
    hasSecondary: false,
  },
};

/** 监测指标下拉选项 */
export const WARNING_METRIC_OPTIONS: SelectOptionItem<WarningMetricType>[] = [
  { value: 'BLOOD_PRESSURE', label: '血压' },
  { value: 'HEART_RATE', label: '心率' },
  { value: 'BLOOD_GLUCOSE', label: '血糖' },
  { value: 'BLOOD_OXYGEN', label: '血氧饱和度' },
];

/** 风险级别下拉选项 */
export const WARNING_RISK_OPTIONS: SelectOptionItem<WarningRiskLevel>[] = [
  { value: 'HIGH', label: '高风险关注' },
  { value: 'MEDIUM', label: '中风险关注' },
  { value: 'LOW', label: '低风险提示' },
];

/** 风险级别标签样式映射 */
export const WARNING_RISK_META: Record<WarningRiskLevel, StatusMeta> = {
  HIGH: { label: '高风险关注', color: 'error' },
  MEDIUM: { label: '中风险关注', color: 'warning' },
  LOW: { label: '低风险提示', color: 'blue' },
};

/** 启停状态选项 */
export const ENABLE_STATUS_OPTIONS: SelectOptionItem<EnableStatus>[] = [
  { value: 'ENABLED', label: '已启用' },
  { value: 'DISABLED', label: '已停用' },
];

/** 比较操作符选项 */
export const THRESHOLD_OPERATOR_OPTIONS: SelectOptionItem<ThresholdOperatorKey>[] = [
  { value: 'gte', label: '≥（大于等于）' },
  { value: 'gt', label: '>（大于）' },
  { value: 'lte', label: '≤（小于等于）' },
  { value: 'lt', label: '<（小于）' },
];

/** 操作符符号映射 */
const OPERATOR_SYMBOL_MAP: Record<ThresholdOperatorKey, string> = {
  gte: '≥',
  gt: '>',
  lte: '≤',
  lt: '<',
};

/**
 * 解析表达式中的单端条件（主值或副值）
 *
 * @param expr 条件表达式对象
 * @param prefix 前缀 primary / secondary
 * @returns 操作符与阈值数值，未配置返回 null
 */
export function extractClause(
  expr: WarningConditionExpr,
  prefix: 'primary' | 'secondary'
): { operator: ThresholdOperatorKey; value: number } | null {
  const keys: ThresholdOperatorKey[] = ['gte', 'gt', 'lte', 'lt'];
  for (const op of keys) {
    const fieldName = `${prefix}${op.charAt(0).toUpperCase()}${op.slice(1)}` as keyof WarningConditionExpr;
    const rawValue = expr[fieldName];
    if (typeof rawValue === 'number' && !Number.isNaN(rawValue)) {
      return { operator: op, value: rawValue };
    }
  }
  return null;
}

/** 单个结构化预警子条件 */
export interface WarningConditionClause {
  /** 指标子项中文名称（如“收缩压”“静息心率”） */
  label: string;
  /** 比较操作符键 */
  operator: ThresholdOperatorKey;
  /** 比较符号（≥ / > / ≤ / <） */
  operatorSymbol: string;
  /** 格式化后的阈值数值文本 */
  valueText: string;
  /** 指标单位 */
  unit: string;
}

/** 解析后的完整预警触发条件结构 */
export interface ParsedWarningCondition {
  /** 条件子句列表（单条件 1 项，双条件 2 项，未配置 0 项） */
  clauses: WarningConditionClause[];
  /** 多条件时的逻辑连接关系，单条件或空条件时为 null */
  logic: ConditionLogic | null;
}

/**
 * 格式化阈值数值显示（血糖整数自动补齐一位小数，符合临床读数习惯）
 *
 * @param metricType 监测指标类型
 * @param value 阈值数值
 * @returns 格式化后的数值文本
 */
function formatThresholdValue(metricType: WarningMetricType, value: number): string {
  if (metricType === 'BLOOD_GLUCOSE' && Number.isInteger(value)) {
    return value.toFixed(1);
  }
  return String(value);
}

/**
 * 解析结构化阈值条件表达式为前端可直接渲染的子句列表与逻辑关系
 *
 * @param metricType 监测指标类型
 * @param expr 结构化条件表达式
 * @returns 解析后的子条件与逻辑关系对象
 */
export function parseWarningCondition(
  metricType: WarningMetricType,
  expr: WarningConditionExpr
): ParsedWarningCondition {
  const meta = WARNING_METRIC_META[metricType];
  const clauses: WarningConditionClause[] = [];

  const primaryClause = extractClause(expr, 'primary');
  if (primaryClause) {
    clauses.push({
      label: meta.primaryLabel,
      operator: primaryClause.operator,
      operatorSymbol: OPERATOR_SYMBOL_MAP[primaryClause.operator],
      valueText: formatThresholdValue(metricType, primaryClause.value),
      unit: meta.unit,
    });
  }

  if (meta.hasSecondary && meta.secondaryLabel) {
    const secondaryClause = extractClause(expr, 'secondary');
    if (secondaryClause) {
      clauses.push({
        label: meta.secondaryLabel,
        operator: secondaryClause.operator,
        operatorSymbol: OPERATOR_SYMBOL_MAP[secondaryClause.operator],
        valueText: formatThresholdValue(metricType, secondaryClause.value),
        unit: meta.unit,
      });
    }
  }

  return {
    clauses,
    logic: clauses.length > 1 ? (expr.logic ?? 'OR') : null,
  };
}

/**
 * 将结构化预警阈值 JSON 翻译为管理员可读的中文自然语言条件
 *
 * @param metricType 监测指标类型
 * @param expr 结构化条件表达式
 * @returns 可读中文条件摘要
 */
export function formatWarningCondition(metricType: WarningMetricType, expr: WarningConditionExpr): string {
  const parsed = parseWarningCondition(metricType, expr);
  if (parsed.clauses.length === 0) {
    return '暂未配置数值阈值';
  }
  const parts = parsed.clauses.map(
    (clause) => `${clause.label} ${clause.operatorSymbol} ${clause.valueText} ${clause.unit}`
  );
  if (parts.length === 1) {
    return parts[0];
  }
  const connector = parsed.logic === 'AND' ? ' 且 ' : ' 或 ';
  return parts.join(connector);
}
