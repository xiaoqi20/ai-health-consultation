/**
 * 健康预警规则契约模型定义（对齐后台预警规则接口契约）
 */
import type {
  EnableStatus,
  WarningConditionExpr,
  WarningMetricType,
  WarningRiskLevel,
} from '/@/constants/business/warning-rule-const';

/** 健康预警规则视图模型 */
export interface HealthWarningRule {
  /** 规则主键 ID */
  id: number;
  /** 规则唯一编码 */
  ruleCode: string;
  /** 监测指标类型 */
  metricType: WarningMetricType;
  /** 风险级别 */
  riskLevel: WarningRiskLevel;
  /** 结构化阈值条件 */
  conditionExpr: WarningConditionExpr;
  /** 预警标题模板 */
  titleTemplate: string;
  /** 健康提示与就医建议模板 */
  adviceTemplate: string;
  /** 规则版本号 */
  version: string;
  /** 启停状态 */
  status: EnableStatus;
  /** 生效时间 */
  effectiveAt: string;
  /** 更新时间 */
  updatedAt: string;
}

/** 新增/编辑健康预警规则提交载荷 */
export interface SaveWarningRuleForm {
  /** 规则唯一编码 */
  ruleCode: string;
  /** 监测指标类型 */
  metricType: WarningMetricType;
  /** 风险级别 */
  riskLevel: WarningRiskLevel;
  /** 结构化阈值条件 */
  conditionExpr: WarningConditionExpr;
  /** 预警标题模板 */
  titleTemplate: string;
  /** 健康建议模板 */
  adviceTemplate: string;
  /** 规则版本号 */
  version: string;
  /** 启停状态 */
  status: EnableStatus;
}
