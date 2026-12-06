<script setup lang="ts">
/**
 * 附近医院新增与编辑抽屉：含机构资料与 GCJ-02 经纬度坐标校验并直连后端提交
 */
import { computed, reactive, ref, shallowRef, watch } from 'vue';
import type { FormInstance, Rule } from 'ant-design-vue/es/form';
import { HOSPITAL_LEVEL_OPTIONS } from '/@/constants/business/medical-const';
import { ENABLE_STATUS_OPTIONS, type EnableStatus } from '/@/constants/business/warning-rule-const';
import { hospitalApi, type AdminHospital, type SaveHospitalForm } from '/@/api/business/hospital-api';

const props = withDefaults(
  defineProps<{
    /** 是否显示抽屉 */
    open: boolean;
    /** 编辑中的医院对象 */
    editingHospital?: AdminHospital | null;
  }>(),
  {
    editingHospital: null,
  }
);

const emit = defineEmits<{
  /** 同步显隐 */
  (event: 'update:open', value: boolean): void;
  /** 保存完成通知父页面刷新 */
  (event: 'saved', hospital: AdminHospital, isEdit: boolean): void;
}>();

const formRef = ref<FormInstance | null>(null);
const submitting = shallowRef(false);

const formState = reactive<{
  name: string;
  levelTag: string;
  province: string;
  city: string;
  address: string;
  phone: string;
  businessHours: string;
  latitude: number | null;
  longitude: number | null;
  bookingUrl: string;
  status: EnableStatus;
}>({
  name: '',
  levelTag: '三级甲等',
  province: '',
  city: '',
  address: '',
  phone: '',
  businessHours: '门诊 08:00-17:00（急诊 24 小时）',
  latitude: null,
  longitude: null,
  bookingUrl: '',
  status: 'ENABLED',
});

const isEdit = computed(() => Boolean(props.editingHospital));

const rules: Record<string, Rule[]> = {
  name: [{ required: true, message: '请输入医院名称', trigger: 'blur' }],
  province: [{ required: true, message: '请输入省份', trigger: 'blur' }],
  city: [{ required: true, message: '请输入城市', trigger: 'blur' }],
  address: [{ required: true, message: '请输入详细地址', trigger: 'blur' }],
  latitude: [{ required: true, type: 'number', min: -90, max: 90, message: '请输入合法纬度（-90~90）', trigger: 'change' }],
  longitude: [{ required: true, type: 'number', min: -180, max: 180, message: '请输入合法经度（-180~180）', trigger: 'change' }],
  bookingUrl: [
    {
      validator: (_rule, value: string) => {
        const trimmed = (value || '').trim();
        if (!trimmed || trimmed.startsWith('http://') || trimmed.startsWith('https://')) {
          return Promise.resolve();
        }
        return Promise.reject(new Error('挂号链接需以 http:// 或 https:// 开头'));
      },
      trigger: 'blur',
    },
  ],
};

watch(
  () => props.open,
  (visible) => {
    if (!visible) {
      return;
    }
    if (props.editingHospital) {
      const h = props.editingHospital;
      formState.name = h.name;
      formState.levelTag = h.levelTag;
      formState.province = h.province;
      formState.city = h.city;
      formState.address = h.address;
      formState.phone = h.phone;
      formState.businessHours = h.businessHours;
      formState.latitude = Number(h.latitude);
      formState.longitude = Number(h.longitude);
      formState.bookingUrl = h.bookingUrl;
      formState.status = h.status;
      formRef.value?.clearValidate();
      return;
    }

    formState.name = '';
    formState.levelTag = '三级甲等';
    formState.province = '';
    formState.city = '';
    formState.address = '';
    formState.phone = '';
    formState.businessHours = '门诊 08:00-17:00（急诊 24 小时）';
    formState.latitude = null;
    formState.longitude = null;
    formState.bookingUrl = '';
    formState.status = 'ENABLED';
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
 * 校验并提交医院信息到后台接口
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

  const payload: SaveHospitalForm = {
    name: formState.name.trim(),
    levelTag: formState.levelTag,
    province: formState.province.trim(),
    city: formState.city.trim(),
    address: formState.address.trim(),
    phone: formState.phone.trim(),
    businessHours: formState.businessHours.trim(),
    latitude: Number(formState.latitude ?? 0),
    longitude: Number(formState.longitude ?? 0),
    bookingUrl: formState.bookingUrl.trim(),
    status: formState.status,
  };

  submitting.value = true;
  try {
    const editingId = props.editingHospital?.id ?? null;
    const saved = editingId
      ? await hospitalApi.updateHospital(editingId, payload)
      : await hospitalApi.createHospital(payload);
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
    :title="isEdit ? `编辑医院 · ${props.editingHospital?.name}` : '新增附近医院'"
    width="580px"
    :closable="!submitting"
    :mask-closable="!submitting"
    :destroy-on-close="true"
    @close="handleClose"
  >
    <a-form ref="formRef" :model="formState" :rules="rules" layout="vertical">
      <a-row :gutter="16">
        <a-col :span="16">
          <a-form-item label="医院名称" name="name">
            <a-input v-model:value="formState.name" placeholder="请输入医疗机构全称" />
          </a-form-item>
        </a-col>
        <a-col :span="8">
          <a-form-item label="医院等级" name="levelTag">
            <a-select v-model:value="formState.levelTag" :options="HOSPITAL_LEVEL_OPTIONS" />
          </a-form-item>
        </a-col>
      </a-row>

      <a-row :gutter="16">
        <a-col :span="12">
          <a-form-item label="所在省份" name="province">
            <a-input v-model:value="formState.province" placeholder="如：北京" />
          </a-form-item>
        </a-col>
        <a-col :span="12">
          <a-form-item label="所在城市" name="city">
            <a-input v-model:value="formState.city" placeholder="如：北京" />
          </a-form-item>
        </a-col>
      </a-row>

      <a-form-item label="详细地址" name="address">
        <a-input v-model:value="formState.address" placeholder="请输入街道门牌号" />
      </a-form-item>

      <a-row :gutter="16">
        <a-col :span="12">
          <a-form-item label="联系电话" name="phone">
            <a-input v-model:value="formState.phone" placeholder="例如：010-69156114" />
          </a-form-item>
        </a-col>
        <a-col :span="12">
          <a-form-item label="启停状态" name="status">
            <a-select v-model:value="formState.status" :options="ENABLE_STATUS_OPTIONS" />
          </a-form-item>
        </a-col>
      </a-row>

      <a-form-item label="门诊 / 营业时间" name="businessHours">
        <a-input v-model:value="formState.businessHours" placeholder="如：门诊 08:00-17:00（急诊 24 小时）" />
      </a-form-item>

      <a-row :gutter="16">
        <a-col :span="12">
          <a-form-item label="纬度（GCJ-02）" name="latitude" extra="用于小程序端距离测算与导航">
            <a-input-number
              v-model:value="formState.latitude"
              :precision="6"
              :step="0.0001"
              placeholder="如 39.912310"
              style="width: 100%"
            />
          </a-form-item>
        </a-col>
        <a-col :span="12">
          <a-form-item label="经度（GCJ-02）" name="longitude" extra="中国常用经度范围 73°~135°">
            <a-input-number
              v-model:value="formState.longitude"
              :precision="6"
              :step="0.0001"
              placeholder="如 116.416020"
              style="width: 100%"
            />
          </a-form-item>
        </a-col>
      </a-row>

      <a-form-item label="外部挂号链接（可选）" name="bookingUrl">
        <a-input v-model:value="formState.bookingUrl" placeholder="预留第三方挂号页面链接，无则留空" />
      </a-form-item>
    </a-form>

    <template #footer>
      <a-space class="drawer-footer-actions">
        <a-button :disabled="submitting" @click="handleClose">取消</a-button>
        <a-button type="primary" :loading="submitting" @click="handleSubmit">保存医院信息</a-button>
      </a-space>
    </template>
  </a-drawer>
</template>

<style scoped lang="less">
.drawer-footer-actions {
  display: flex;
  justify-content: flex-end;
  width: 100%;
}
</style>
