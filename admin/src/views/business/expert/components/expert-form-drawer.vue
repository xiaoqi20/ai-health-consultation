<script setup lang="ts">
/**
 * 在线专家新增与编辑抽屉：双栏栅格资料与服务能力配置并直连后端接口提交
 */
import { computed, reactive, ref, shallowRef, watch } from 'vue';
import type { FormInstance, Rule } from 'ant-design-vue/es/form';
import {
  DEPARTMENT_OPTIONS,
  EXPERT_STATUS_OPTIONS,
  EXPERT_TITLE_OPTIONS,
  type ExpertStatus,
} from '/@/constants/business/medical-const';
import { expertApi, type AdminExpert, type SaveExpertForm } from '/@/api/business/expert-api';

const props = withDefaults(
  defineProps<{
    /** 是否显示抽屉 */
    open: boolean;
    /** 编辑中的专家资料 */
    editingExpert?: AdminExpert | null;
  }>(),
  {
    editingExpert: null,
  }
);

const emit = defineEmits<{
  /** 同步显隐 */
  (event: 'update:open', value: boolean): void;
  /** 保存完成通知父页面刷新 */
  (event: 'saved', expert: AdminExpert, isEdit: boolean): void;
}>();

const formRef = ref<FormInstance | null>(null);
const submitting = shallowRef(false);

/** 表单数据模型 */
const formState = reactive<{
  name: string;
  avatarUrl: string;
  title: string;
  department: string;
  hospitalName: string;
  province: string;
  city: string;
  specialtyTags: string[];
  bio: string;
  textConsultPoints: number;
  voiceEnabled: boolean;
  videoEnabled: boolean;
  status: ExpertStatus;
}>({
  name: '',
  avatarUrl: '',
  title: '主任医师',
  department: '内科',
  hospitalName: '',
  province: '',
  city: '',
  specialtyTags: [],
  bio: '',
  textConsultPoints: 10,
  voiceEnabled: false,
  videoEnabled: false,
  status: 'ONLINE',
});

const isEdit = computed(() => Boolean(props.editingExpert));

const rules: Record<string, Rule[]> = {
  name: [{ required: true, message: '请输入专家姓名', trigger: 'blur' }],
  avatarUrl: [
    {
      validator: (_rule, value: string) => {
        const trimmed = (value || '').trim();
        if (!trimmed || trimmed.startsWith('http://') || trimmed.startsWith('https://') || trimmed.startsWith('/')) {
          return Promise.resolve();
        }
        return Promise.reject(new Error('头像地址需以 http://、https:// 或 / 开头'));
      },
      trigger: 'blur',
    },
  ],
  title: [{ required: true, message: '请选择职称', trigger: 'change' }],
  department: [{ required: true, message: '请选择所属科室', trigger: 'change' }],
  hospitalName: [{ required: true, message: '请输入执业医院名称', trigger: 'blur' }],
  province: [{ required: true, message: '请输入所在省份', trigger: 'blur' }],
  city: [{ required: true, message: '请输入所在城市', trigger: 'blur' }],
  specialtyTags: [
    {
      required: true,
      type: 'array',
      min: 1,
      message: '请至少填写 1 个擅长领域标签',
      trigger: 'change',
    },
  ],
  textConsultPoints: [{ required: true, message: '请设置文字咨询积分', trigger: 'change' }],
};

watch(
  () => props.open,
  (visible) => {
    if (!visible) {
      return;
    }
    if (props.editingExpert) {
      const target = props.editingExpert;
      formState.name = target.name;
      formState.avatarUrl = target.avatarUrl;
      formState.title = target.title;
      formState.department = target.department;
      formState.hospitalName = target.hospitalName;
      formState.province = target.province;
      formState.city = target.city;
      formState.specialtyTags = [...target.specialtyTags];
      formState.bio = target.bio;
      formState.textConsultPoints = target.textConsultPoints;
      formState.voiceEnabled = target.voiceEnabled;
      formState.videoEnabled = target.videoEnabled;
      formState.status = target.status;
      formRef.value?.clearValidate();
      return;
    }

    formState.name = '';
    formState.avatarUrl = '';
    formState.title = '主任医师';
    formState.department = '内科';
    formState.hospitalName = '';
    formState.province = '';
    formState.city = '';
    formState.specialtyTags = [];
    formState.bio = '';
    formState.textConsultPoints = 10;
    formState.voiceEnabled = false;
    formState.videoEnabled = false;
    formState.status = 'ONLINE';
    formRef.value?.clearValidate();
  }
);

function handleClose(): void {
  if (submitting.value) {
    return;
  }
  emit('update:open', false);
}

/**
 * 校验并提交在线专家资料至后台接口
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

  const payload: SaveExpertForm = {
    name: formState.name.trim(),
    avatarUrl: formState.avatarUrl.trim(),
    title: formState.title,
    department: formState.department,
    hospitalName: formState.hospitalName.trim(),
    province: formState.province.trim(),
    city: formState.city.trim(),
    specialtyTags: formState.specialtyTags.map((tag) => tag.trim()).filter(Boolean),
    bio: formState.bio.trim(),
    textConsultPoints: formState.textConsultPoints,
    voiceEnabled: formState.voiceEnabled,
    videoEnabled: formState.videoEnabled,
    status: formState.status,
  };

  submitting.value = true;
  try {
    const editingId = props.editingExpert?.id ?? null;
    const saved = editingId
      ? await expertApi.updateExpert(editingId, payload)
      : await expertApi.createExpert(payload);
    emit('saved', saved, Boolean(editingId));
    emit('update:open', false);
  } catch {
    // 错误提示已由 axios 统一处理
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <a-drawer
    :open="props.open"
    :title="isEdit ? `编辑专家 · ${props.editingExpert?.name}` : '新增在线专家'"
    width="640px"
    :closable="!submitting"
    :mask-closable="!submitting"
    :destroy-on-close="true"
    @close="handleClose"
  >
    <a-form ref="formRef" :model="formState" :rules="rules" layout="vertical">
      <a-row :gutter="16">
        <a-col :span="12">
          <a-form-item label="专家姓名" name="name">
            <a-input v-model:value="formState.name" placeholder="请输入专家真实姓名" />
          </a-form-item>
        </a-col>
        <a-col :span="12">
          <a-form-item label="医师职称" name="title">
            <a-select v-model:value="formState.title" :options="EXPERT_TITLE_OPTIONS" />
          </a-form-item>
        </a-col>
      </a-row>

      <a-row :gutter="16">
        <a-col :span="12">
          <a-form-item label="所属科室" name="department">
            <a-select v-model:value="formState.department" :options="DEPARTMENT_OPTIONS" />
          </a-form-item>
        </a-col>
        <a-col :span="12">
          <a-form-item label="执业医院" name="hospitalName">
            <a-input v-model:value="formState.hospitalName" placeholder="例如：北京协和医院" />
          </a-form-item>
        </a-col>
      </a-row>

      <a-row :gutter="16">
        <a-col :span="8">
          <a-form-item label="所在省份" name="province">
            <a-input v-model:value="formState.province" placeholder="如：北京" />
          </a-form-item>
        </a-col>
        <a-col :span="8">
          <a-form-item label="所在城市" name="city">
            <a-input v-model:value="formState.city" placeholder="如：北京" />
          </a-form-item>
        </a-col>
        <a-col :span="8">
          <a-form-item label="接诊状态" name="status">
            <a-select v-model:value="formState.status" :options="EXPERT_STATUS_OPTIONS" />
          </a-form-item>
        </a-col>
      </a-row>

      <a-form-item label="专家头像地址（可选）" name="avatarUrl" extra="支持公开网络图片 URL（https://...）或站内相对路径，留空则显示姓名首字头像">
        <div class="avatar-input-row">
          <a-input
            v-model:value="formState.avatarUrl"
            placeholder="https://example.com/avatar.jpg"
            allow-clear
          />
          <a-avatar :size="36" :src="formState.avatarUrl.trim() || undefined" class="avatar-preview">
            {{ (formState.name.trim() || '专').slice(0, 1) }}
          </a-avatar>
        </div>
      </a-form-item>

      <a-form-item label="擅长领域标签（输入后按回车确认）" name="specialtyTags">
        <a-select
          v-model:value="formState.specialtyTags"
          mode="tags"
          placeholder="例如：高血压管理、糖尿病随访"
          :token-separators="[',', '，']"
        />
      </a-form-item>

      <a-row :gutter="16">
        <a-col :span="8">
          <a-form-item label="文字咨询消耗积分" name="textConsultPoints">
            <a-input-number v-model:value="formState.textConsultPoints" :min="0" :max="999" addon-after="积分" style="width: 100%" />
          </a-form-item>
        </a-col>
        <a-col :span="8">
          <a-form-item label="语音咨询（P2 预留）">
            <a-switch v-model:checked="formState.voiceEnabled" checked-children="开放" un-checked-children="关闭" />
          </a-form-item>
        </a-col>
        <a-col :span="8">
          <a-form-item label="视频咨询（P2 预留）">
            <a-switch v-model:checked="formState.videoEnabled" checked-children="开放" un-checked-children="关闭" />
          </a-form-item>
        </a-col>
      </a-row>

      <a-form-item label="专家履历与个人简介" name="bio">
        <a-textarea
          v-model:value="formState.bio"
          :rows="4"
          show-count
          :maxlength="500"
          placeholder="请输入专家从业年限、主攻方向及患者沟通说明"
        />
      </a-form-item>
    </a-form>

    <template #footer>
      <a-space class="drawer-footer-actions">
        <a-button :disabled="submitting" @click="handleClose">取消</a-button>
        <a-button type="primary" :loading="submitting" @click="handleSubmit">保存专家信息</a-button>
      </a-space>
    </template>
  </a-drawer>
</template>

<style scoped lang="less">
.avatar-input-row {
  display: flex;
  align-items: center;
  gap: 12px;
}

.avatar-preview {
  flex-shrink: 0;
  background-color: #165dff;
  color: #ffffff;
  font-weight: 600;
}

.drawer-footer-actions {
  display: flex;
  justify-content: flex-end;
  width: 100%;
}
</style>
