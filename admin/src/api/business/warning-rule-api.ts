/**
 * 健康预警规则契约模型与管理端接口封装（/api/admin/warning-rules/**）
 */
import { getRequest, postRequest, putRequest } from '/@/lib/axios';
import type { PageParamModel } from '/@/api/base-model/page-param-model';
import type { PageResultModel } from '/@/api/base-model/page-result-model';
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
  /** 审核管理员编号 */
  reviewedBy?: number | null;
  /** 生效时间 */
  effectiveAt: string | null;
  /** 创建时间 */
  createdAt?: string;
  /** 更新时间 */
  updatedAt: string;
}

/** 分页查询健康预警规则参数 */
export interface WarningRuleQuery extends PageParamModel {
  /** 关键词（规则编码 / 标题模板 / 建议模板） */
  keyword?: string;
  /** 监测指标类型 */
  metricType?: WarningMetricType;
  /** 风险级别 */
  riskLevel?: WarningRiskLevel;
  /** 启停状态 */
  status?: EnableStatus;
}

/** 新增健康预警规则提交载荷 */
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

/** 编辑健康预警规则提交载荷（编码不可修改） */
export type UpdateWarningRuleForm = Omit<SaveWarningRuleForm, 'ruleCode'>;

/**
 * 清理查询参数中的空字符串与未定义字段
 *
 * @param query 分页与筛选参数
 * @returns 规范化后的查询参数对象
 */
function buildQueryParams(query: WarningRuleQuery): Record<string, unknown> {
  const params: Record<string, unknown> = {
    pageNum: query.pageNum,
    pageSize: query.pageSize,
  };
  const trimmedKeyword = query.keyword?.trim();
  if (trimmedKeyword) {
    params.keyword = trimmedKeyword;
  }
  if (query.metricType) {
    params.metricType = query.metricType;
  }
  if (query.riskLevel) {
    params.riskLevel = query.riskLevel;
  }
  if (query.status) {
    params.status = query.status;
  }
  return params;
}

export const warningRuleApi = {
  /**
   * 分页查询健康预警规则
   *
   * @param query 查询与分页参数
   * @returns 健康预警规则分页结果
   */
  pageRules(query: WarningRuleQuery): Promise<PageResultModel<HealthWarningRule>> {
    return getRequest<PageResultModel<HealthWarningRule>>(
      '/admin/warning-rules',
      buildQueryParams(query)
    );
  },

  /**
   * 新增健康预警规则
   *
   * @param payload 新增规则载荷
   * @returns 新建后的预警规则视图
   */
  createRule(payload: SaveWarningRuleForm): Promise<HealthWarningRule> {
    return postRequest<HealthWarningRule>('/admin/warning-rules', payload);
  },

  /**
   * 编辑指定健康预警规则
   *
   * @param id 规则主键 ID
   * @param payload 编辑规则载荷
   * @returns 更新后的预警规则视图
   */
  updateRule(id: number, payload: UpdateWarningRuleForm): Promise<HealthWarningRule> {
    return putRequest<HealthWarningRule>(`/admin/warning-rules/${id}`, payload);
  },

  /**
   * 切换指定健康预警规则启停状态
   *
   * @param id 规则主键 ID
   * @param status 目标启停状态
   * @returns 更新后的预警规则视图
   */
  updateStatus(id: number, status: EnableStatus): Promise<HealthWarningRule> {
    return putRequest<HealthWarningRule>(`/admin/warning-rules/${id}/status`, { status });
  },
};
