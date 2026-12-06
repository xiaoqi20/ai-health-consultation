<script setup lang="ts">
/**
 * 健康预警规则配置抽屉：提供可视化阈值条件积木编辑、实时中文预览与真实后端保存
 */
import { computed, reactive, ref, shallowRef, watch } from 'vue';
import { message } from 'ant-design-vue';
import type { FormInstance, Rule } from 'ant-design-vue/es/form';
import {
  ENABLE_STATUS_OPTIONS,
  THRESHOLD_OPERATOR_OPTIONS,
  WARNING_METRIC_META,
  WARNING_METRIC_OPTIONS,
  WARNING_RISK_OPTIONS,
  extractClause,
  type ConditionLogic,
  type EnableStatus,
  type ThresholdOperatorKey,
  type WarningConditionExpr,
  type WarningMetricType,
  type WarningRiskLevel,
} from '/@/constants/business/warning-rule-const';
import {
  warningRuleApi,
  type HealthWarningRule,
} from '/@/api/business/warning-rule-api';
import WarningConditionDisplay from './warning-condition-display.vue';

/** 各指标合理生理校验范围（与后端 HealthMetricType 保持一致） */
const METRIC_RANGE_LIMITS: Record<
  WarningMetricType,
  { minPrimary: number; maxPrimary: number; minSecondary?: number; maxSecondary?: number }
> = {
  BLOOD_PRESSURE: { minPrimary: 50, maxPrimary: 260, minSecondary: 30, maxSecondary: 160 },
  HEART_RATE: { minPrimary: 30, maxPrimary: 240 },
  BLOOD_GLUCOSE: { minPrimary: 1.0, maxPrimary: 35.0 },
  BLOOD_OXYGEN: { minPrimary: 50, maxPrimary: 100 },
};

const props = withDefaults(
  defineProps<{
    /** 是否显示抽屉 */
    open: boolean;
    /** 编辑时的规则对象 */
    editingRule?: HealthWarningRule | null;
  }>(),
  {
    editingRule: null,
  }
);

const emit = defineEmits<{
  /** 同步抽屉显隐 */
  (event: 'update:open', value: boolean): void;
  /** 保存成功通知父列表刷新 */
  (event: 'saved', rule: HealthWarningRule, isEdit: boolean): void;
}>();

const formRef = ref<FormInstance | null>(null);
const submitting = shallowRef(false);

/** 表单字段状态（可视化拆解主/副值条件） */
const formState = reactive<{
  ruleCode: string;
  metricType: WarningMetricType;
  riskLevel: WarningRiskLevel;
  version: string;
  status: EnableStatus;
  primaryOp: ThresholdOperatorKey;
  primaryValue: number | null;
  secondaryEnabled: boolean;
  secondaryOp: ThresholdOperatorKey;
  secondaryValue: number | null;
  logic: ConditionLogic;
  titleTemplate: string;
  adviceTemplate: string;
}>({
  ruleCode: '',
  metricType: 'BLOOD_PRESSURE',
  riskLevel: 'MEDIUM',
  version: 'v1.0',
  status: 'ENABLED',
  primaryOp: 'gte',
  primaryValue: 140,
  secondaryEnabled: true,
  secondaryOp: 'gte',
  secondaryValue: 90,
  logic: 'OR',
  titleTemplate: '',
  adviceTemplate: '',
});

const isEdit = computed(() => Boolean(props.editingRule));

/** 抽屉标题 */
const drawerTitle = computed(() => {
  if (!isEdit.value) {
    return '新增健康预警规则';
  }
  return props.editingRule?.titleTemplate
    ? `编辑预警规则 · ${props.editingRule.titleTemplate}`
    : '编辑健康预警规则';
});

/** 当前指标的元数据（单位、主副值名称） */
const currentMetricMeta = computed(() => WARNING_METRIC_META[formState.metricType]);

/** 当前指标的生理阈值输入边界 */
const currentRangeLimits = computed(() => METRIC_RANGE_LIMITS[formState.metricType]);

/** 根据当前可视化字段组装为标准 conditionExpr 对象 */
const builtConditionExpr = computed<WarningConditionExpr>(() => {
  const expr: WarningConditionExpr = {};
  if (typeof formState.primaryValue === 'number' && !Number.isNaN(formState.primaryValue)) {
    const primaryKey = `primary${formState.primaryOp.charAt(0).toUpperCase()}${formState.primaryOp.slice(1)}` as keyof WarningConditionExpr;
    (expr as Record<string, number | ConditionLogic>)[primaryKey] = formState.primaryValue;
  }

  if (currentMetricMeta.value.hasSecondary && formState.secondaryEnabled && typeof formState.secondaryValue === 'number') {
    const secondaryKey = `secondary${formState.secondaryOp.charAt(0).toUpperCase()}${formState.secondaryOp.slice(1)}` as keyof WarningConditionExpr;
    (expr as Record<string, number | ConditionLogic>)[secondaryKey] = formState.secondaryValue;
    expr.logic = formState.logic;
  }
  return expr;
});

/** 表单校验规则 */
const rules: Record<string, Rule[]> = {
  ruleCode: [
    { required: true, message: '请输入规则唯一编码', trigger: 'blur' },
    {
      pattern: /^[A-Za-z0-9_]+$/,
      message: '编码仅支持字母、数字与下划线（如 BP_HIGH_MEDIUM）',
      trigger: 'blur',
    },
  ],
  metricType: [{ required: true, message: '请选择监测指标', trigger: 'change' }],
  riskLevel: [{ required: true, message: '请选择风险级别', trigger: 'change' }],
  titleTemplate: [
    { required: true, message: '请输入预警标题模板', trigger: 'blur' },
    { max: 128, message: '预警标题模板长度不能超过 128 个字符', trigger: 'blur' },
  ],
  adviceTemplate: [
    { required: true, message: '请输入健康提示与就医建议模板', trigger: 'blur' },
    { max: 1000, message: '健康建议模板长度不能超过 1000 个字符', trigger: 'blur' },
  ],
};

/**
 * 切换指标类型时重置合理默认值
 *
 * @param value 监测指标值
 */
function handleMetricChange(value: unknown): void {
  const metric = (value as WarningMetricType) || 'BLOOD_PRESSURE';
  if (metric === 'BLOOD_PRESSURE') {
    formState.primaryOp = 'gte';
    formState.primaryValue = 140;
    formState.secondaryEnabled = true;
    formState.secondaryOp = 'gte';
    formState.secondaryValue = 90;
    formState.logic = 'OR';
    return;
  }
  formState.secondaryEnabled = false;
  formState.secondaryValue = null;
  if (metric === 'HEART_RATE') {
    formState.primaryOp = 'gt';
    formState.primaryValue = 100;
  } else if (metric === 'BLOOD_GLUCOSE') {
    formState.primaryOp = 'gte';
    formState.primaryValue = 7.0;
  } else {
    formState.primaryOp = 'lt';
    formState.primaryValue = 94;
  }
}

watch(
  () => props.open,
  (visible) => {
    if (!visible) {
      return;
    }
    if (props.editingRule) {
      const rule = props.editingRule;
      formState.ruleCode = rule.ruleCode;
      formState.metricType = rule.metricType;
      formState.riskLevel = rule.riskLevel;
      formState.version = rule.version;
      formState.status = rule.status;
      formState.titleTemplate = rule.titleTemplate;
      formState.adviceTemplate = rule.adviceTemplate;

      const primary = extractClause(rule.conditionExpr, 'primary');
      formState.primaryOp = primary?.operator ?? 'gte';
      formState.primaryValue = primary?.value ?? null;

      const secondary = extractClause(rule.conditionExpr, 'secondary');
      formState.secondaryEnabled = Boolean(secondary) && WARNING_METRIC_META[rule.metricType].hasSecondary;
      formState.secondaryOp = secondary?.operator ?? 'gte';
      formState.secondaryValue = secondary?.value ?? null;
      formState.logic = rule.conditionExpr.logic ?? 'OR';
      formRef.value?.clearValidate();
      return;
    }

    formState.ruleCode = '';
    formState.metricType = 'BLOOD_PRESSURE';
    formState.riskLevel = 'MEDIUM';
    formState.version = 'v1.0';
    formState.status = 'ENABLED';
    handleMetricChange('BLOOD_PRESSURE');
    formState.titleTemplate = '';
    formState.adviceTemplate = '';
    formRef.value?.clearValidate();
  }
);

/**
 * 关闭抽屉（提交期间阻止关闭）
 */
function handleClose(): void {
  if (submitting.value) {
    return;
  }
  emit('update:open', false);
}

/**
 * 校验并提交规则表单到后端
 */
async function handleSubmit(): Promise<void> {
  if (!formRef.value || submitting.value) {
    return;
  }
  try {
    await formRef.value.validate();
  } catch {
    return;
  }

  const limits = currentRangeLimits.value;
  if (formState.primaryValue === null || Number.isNaN(formState.primaryValue)) {
    message.warning(`请填写${currentMetricMeta.value.primaryLabel}触发阈值`);
    return;
  }
  if (formState.primaryValue < limits.minPrimary || formState.primaryValue > limits.maxPrimary) {
    message.warning(
      `${currentMetricMeta.value.primaryLabel}阈值需在 ${limits.minPrimary}~${limits.maxPrimary} ${currentMetricMeta.value.unit} 之间`
    );
    return;
  }

  if (currentMetricMeta.value.hasSecondary && formState.secondaryEnabled) {
    if (formState.secondaryValue === null || Number.isNaN(formState.secondaryValue)) {
      message.warning(`请填写${currentMetricMeta.value.secondaryLabel ?? '副值'}触发阈值或关闭副值条件`);
      return;
    }
    if (
      typeof limits.minSecondary === 'number' &&
      typeof limits.maxSecondary === 'number' &&
      (formState.secondaryValue < limits.minSecondary || formState.secondaryValue > limits.maxSecondary)
    ) {
      message.warning(
        `${currentMetricMeta.value.secondaryLabel ?? '副值'}阈值需在 ${limits.minSecondary}~${limits.maxSecondary} ${currentMetricMeta.value.unit} 之间`
      );
      return;
    }
  }

  submitting.value = true;
  try {
    let savedRule: HealthWarningRule;
    if (props.editingRule) {
      savedRule = await warningRuleApi.updateRule(props.editingRule.id, {
        metricType: formState.metricType,
        riskLevel: formState.riskLevel,
        conditionExpr: builtConditionExpr.value,
        titleTemplate: formState.titleTemplate.trim(),
        adviceTemplate: formState.adviceTemplate.trim(),
        version: formState.version.trim() || 'v1.0',
        status: formState.status,
      });
    } else {
      savedRule = await warningRuleApi.createRule({
        ruleCode: formState.ruleCode.trim().toUpperCase(),
        metricType: formState.metricType,
        riskLevel: formState.riskLevel,
        conditionExpr: builtConditionExpr.value,
        titleTemplate: formState.titleTemplate.trim(),
        adviceTemplate: formState.adviceTemplate.trim(),
        version: formState.version.trim() || 'v1.0',
        status: formState.status,
      });
    }
    emit('saved', savedRule, Boolean(props.editingRule));
    emit('update:open', false);
  } catch {
    // 错误提示已由 axios 统一处理，此处保留表单便于用户修改
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <a-drawer
    :open="props.open"
    :title="drawerTitle"
    width="640px"
    :closable="!submitting"
    :mask-closable="!submitting"
    :destroy-on-close="true"
    @close="handleClose"
  >
    <a-form ref="formRef" :model="formState" :rules="rules" layout="vertical">
      <a-row :gutter="16">
        <a-col :span="12">
          <a-form-item label="规则唯一编码" name="ruleCode">
            <a-input
              v-model:value="formState.ruleCode"
              :disabled="isEdit"
              placeholder="如 BP_HIGH_HIGH"
            />
          </a-form-item>
        </a-col>
        <a-col :span="12">
          <a-form-item label="监测指标" name="metricType">
            <a-select
              v-model:value="formState.metricType"
              :options="WARNING_METRIC_OPTIONS"
              @change="handleMetricChange"
            />
          </a-form-item>
        </a-col>
      </a-row>

      <a-row :gutter="16">
        <a-col :span="8">
          <a-form-item label="风险级别" name="riskLevel">
            <a-select v-model:value="formState.riskLevel" :options="WARNING_RISK_OPTIONS" />
          </a-form-item>
        </a-col>
        <a-col :span="8">
          <a-form-item label="版本号" name="version">
            <a-input v-model:value="formState.version" placeholder="v1.0" />
          </a-form-item>
        </a-col>
        <a-col :span="8">
          <a-form-item label="规则状态" name="status">
            <a-select v-model:value="formState.status" :options="ENABLE_STATUS_OPTIONS" />
          </a-form-item>
        </a-col>
      </a-row>

      <!-- 可视化阈值积木配置区 -->
      <div class="condition-builder">
        <div class="builder-header">
          <span class="builder-title">触发阈值条件配置</span>
          <span class="builder-unit">
            单位：{{ currentMetricMeta.unit }}（有效区间 {{ currentRangeLimits.minPrimary }}~{{ currentRangeLimits.maxPrimary }}）
          </span>
        </div>

        <div class="condition-row">
          <span class="condition-label">{{ currentMetricMeta.primaryLabel }}</span>
          <a-select v-model:value="formState.primaryOp" :options="THRESHOLD_OPERATOR_OPTIONS" style="width: 165px" />
          <a-input-number
            v-model:value="formState.primaryValue"
            :min="currentRangeLimits.minPrimary"
            :max="currentRangeLimits.maxPrimary"
            :step="formState.metricType === 'BLOOD_GLUCOSE' ? 0.1 : 1"
            :addon-after="currentMetricMeta.unit"
            style="width: 185px"
          />
        </div>

        <template v-if="currentMetricMeta.hasSecondary">
          <div class="secondary-toggle-row">
            <a-checkbox v-model:checked="formState.secondaryEnabled">
              同时校验{{ currentMetricMeta.secondaryLabel }}条件
            </a-checkbox>
            <a-radio-group
              v-if="formState.secondaryEnabled"
              v-model:value="formState.logic"
              size="small"
              button-style="solid"
            >
              <a-radio-button value="OR">任一满足（或）</a-radio-button>
              <a-radio-button value="AND">同时满足（且）</a-radio-button>
            </a-radio-group>
          </div>

          <div v-if="formState.secondaryEnabled" class="condition-row">
            <span class="condition-label">{{ currentMetricMeta.secondaryLabel }}</span>
            <a-select v-model:value="formState.secondaryOp" :options="THRESHOLD_OPERATOR_OPTIONS" style="width: 165px" />
            <a-input-number
              v-model:value="formState.secondaryValue"
              :min="currentRangeLimits.minSecondary ?? 0"
              :max="currentRangeLimits.maxSecondary ?? 300"
              :step="1"
              :addon-after="currentMetricMeta.unit"
              style="width: 185px"
            />
          </div>
        </template>

        <div class="condition-preview">
          <span class="preview-label">规则生效条件预览：</span>
          <WarningConditionDisplay :metric-type="formState.metricType" :condition-expr="builtConditionExpr" />
        </div>
      </div>

      <a-form-item label="预警标题模板" name="titleTemplate">
        <a-input v-model:value="formState.titleTemplate" placeholder="例如：血压明显升高提示" />
      </a-form-item>

      <a-form-item
        label="健康提示与就医建议模板"
        name="adviceTemplate"
        extra="文案仅作为健康监测提醒与就医参考，禁止包含临床确诊或处方用语。"
      >
        <a-textarea
          v-model:value="formState.adviceTemplate"
          :rows="4"
          show-count
          :maxlength="500"
          placeholder="请输入经审校的健康提示与就医指引内容"
        />
      </a-form-item>
    </a-form>

    <template #footer>
      <a-space class="drawer-footer-actions">
        <a-button :disabled="submitting" @click="handleClose">取消</a-button>
        <a-button type="primary" :loading="submitting" @click="handleSubmit">保存规则</a-button>
      </a-space>
    </template>
  </a-drawer>
</template>

<style scoped lang="less">
.condition-builder {
  margin-bottom: 20px;
  padding: 14px 16px;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  background-color: #f8fafc;
}

.builder-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.builder-title {
  font-weight: 600;
  color: #1d2129;
}

.builder-unit {
  font-size: 12px;
  color: #64748b;
}

.condition-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 10px;
}

.condition-label {
  min-width: 76px;
  font-weight: 500;
  color: #334155;
}

.secondary-toggle-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
  margin: 8px 0 12px;
}

.condition-preview {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 6px;
  padding: 10px 12px;
  border-radius: 8px;
  background-color: #eef4ff;
  font-size: 13px;

  /* 预览浅蓝底上让白色胶囊边框更分明 */
  :deep(.condition-chip) {
    background-color: #ffffff;
    border-color: #dbeafe;
  }
}

.preview-label {
  color: #4e5969;
  font-weight: 500;
}

.drawer-footer-actions {
  display: flex;
  justify-content: flex-end;
  width: 100%;
}
</style>
