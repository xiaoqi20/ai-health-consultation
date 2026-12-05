<script setup lang="ts">
/**
 * RAG 医学知识库上传与编辑弹窗
 */
import { computed, reactive, ref, shallowRef, watch } from 'vue';
import { message } from 'ant-design-vue';
import type { FormInstance, Rule } from 'ant-design-vue/es/form';
import type { UploadFile, UploadProps } from 'ant-design-vue';
import { InboxOutlined } from '@ant-design/icons-vue';
import {
  KNOWLEDGE_CATEGORY_OPTIONS,
  KNOWLEDGE_REVIEW_STATUS_OPTIONS,
  type KnowledgeCategory,
  type KnowledgeReviewStatus,
} from '/@/constants/business/knowledge-const';
import {
  knowledgeApi,
  type RagKnowledgeDoc,
} from '/@/api/business/knowledge-api';

const props = withDefaults(
  defineProps<{
    /** 是否显示弹窗 */
    open: boolean;
    /** 编辑时的目标文档，不传则为上传新建 */
    editingDoc?: RagKnowledgeDoc | null;
  }>(),
  {
    editingDoc: null,
  }
);

const emit = defineEmits<{
  /** 同步弹窗显隐 */
  (event: 'update:open', value: boolean): void;
  /** 新建或更新成功后回传最新文档与模式标记 */
  (event: 'success', doc: RagKnowledgeDoc, isEditMode: boolean): void;
}>();

const formRef = ref<FormInstance | null>(null);
const fileList = ref<UploadFile[]>([]);
const selectedFile = shallowRef<File | null>(null);
const submitting = shallowRef(false);

/** 表单数据模型 */
const formState = reactive<{
  title: string;
  category: KnowledgeCategory;
  source: string;
  version: string;
  reviewStatus: KnowledgeReviewStatus;
  autoIndex: boolean;
  fileName: string;
  fileExt: string;
}>({
  title: '',
  category: '慢病',
  source: '',
  version: 'v1.0',
  reviewStatus: 'DRAFT',
  autoIndex: true,
  fileName: '',
  fileExt: '',
});

/** 当前是否为编辑模式 */
const isEdit = computed(() => Boolean(props.editingDoc));

/** 是否因已归档禁用自动入库 */
const autoIndexDisabled = computed(() => formState.reviewStatus === 'ARCHIVED');

/** 表单校验规则 */
const rules: Record<string, Rule[]> = {
  title: [
    { required: true, message: '请输入文档标题', trigger: 'blur' },
    { max: 200, message: '标题长度不能超过 200 个字符', trigger: 'blur' },
  ],
  category: [{ required: true, message: '请选择医学分类', trigger: 'change' }],
  source: [{ max: 128, message: '权威出处不能超过 128 个字符', trigger: 'blur' }],
  version: [
    { required: true, message: '请输入版本号，如 v1.0', trigger: 'blur' },
    { max: 32, message: '版本号长度不能超过 32 个字符', trigger: 'blur' },
  ],
  reviewStatus: [{ required: true, message: '请选择审校状态', trigger: 'change' }],
};

/** 允许上传的文档扩展名 */
const ALLOWED_EXTS = new Set(['pdf', 'txt', 'md']);

/**
 * 重置表单至初始状态
 */
function resetFormState(): void {
  formState.title = '';
  formState.category = '慢病';
  formState.source = '';
  formState.version = 'v1.0';
  formState.reviewStatus = 'DRAFT';
  formState.autoIndex = true;
  formState.fileName = '';
  formState.fileExt = '';
  selectedFile.value = null;
  fileList.value = [];
  formRef.value?.clearValidate();
}

watch(
  () => props.open,
  (visible) => {
    if (!visible) {
      return;
    }
    if (props.editingDoc) {
      formState.title = props.editingDoc.title;
      formState.category = props.editingDoc.category;
      formState.source = props.editingDoc.source;
      formState.version = props.editingDoc.version;
      formState.reviewStatus = props.editingDoc.reviewStatus;
      formState.fileName = props.editingDoc.fileName;
      formState.fileExt = props.editingDoc.fileExt;
      selectedFile.value = null;
      fileList.value = [];
      formRef.value?.clearValidate();
      return;
    }
    resetFormState();
  }
);

watch(
  () => formState.reviewStatus,
  (status) => {
    // 已归档文档不参与新召回，自动关闭自动入库选项
    if (!isEdit.value && status === 'ARCHIVED') {
      formState.autoIndex = false;
    }
  }
);

/**
 * 拦截本地文件选择：校验格式与体积后保存原生 File 对象并自动回填标题
 */
const handleBeforeUpload: UploadProps['beforeUpload'] = (file) => {
  const ext = file.name.split('.').pop()?.toLowerCase() ?? '';
  if (!ALLOWED_EXTS.has(ext)) {
    message.warning('仅支持上传 PDF、TXT、MD 格式文档');
    return false;
  }
  if (file.size > 10 * 1024 * 1024) {
    message.warning('单个文档不能超过 10MB');
    return false;
  }

  selectedFile.value = file;
  formState.fileName = file.name;
  formState.fileExt = ext;
  if (!formState.title.trim()) {
    formState.title = file.name.replace(/\.[^.]+$/, '');
  }
  fileList.value = [
    {
      uid: file.uid,
      name: file.name,
      status: 'done',
      size: file.size,
    },
  ];
  return false;
};

/**
 * 移除已选文件
 */
function handleRemoveFile(): void {
  selectedFile.value = null;
  formState.fileName = '';
  formState.fileExt = '';
  fileList.value = [];
}

/**
 * 关闭弹窗
 */
function handleCancel(): void {
  if (submitting.value) {
    return;
  }
  emit('update:open', false);
}

/**
 * 校验并提交表单至后端服务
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

  if (!isEdit.value && !selectedFile.value) {
    message.warning('请先选择待上传的医学文档（PDF / TXT / MD）');
    return;
  }

  submitting.value = true;
  try {
    let savedDoc: RagKnowledgeDoc;
    if (props.editingDoc) {
      savedDoc = await knowledgeApi.updateDoc(props.editingDoc.id, {
        title: formState.title.trim(),
        category: formState.category,
        source: formState.source.trim(),
        version: formState.version.trim(),
        reviewStatus: formState.reviewStatus,
      });
    } else {
      const file = selectedFile.value;
      if (!file) {
        return;
      }
      savedDoc = await knowledgeApi.createDoc({
        file,
        title: formState.title.trim(),
        category: formState.category,
        source: formState.source.trim(),
        version: formState.version.trim(),
        reviewStatus: formState.reviewStatus,
        autoIndex: formState.autoIndex && !autoIndexDisabled.value,
      });
    }
    emit('success', savedDoc, isEdit.value);
    emit('update:open', false);
  } catch {
    // 统一错误提示已由 axios 拦截器弹出，保持弹窗开启以便管理员修正重试
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <a-modal
    :open="props.open"
    :title="isEdit ? '编辑知识库文档' : '上传医学知识文档'"
    width="560px"
    :confirm-loading="submitting"
    :mask-closable="!submitting"
    :closable="!submitting"
    :destroy-on-close="true"
    @ok="handleSubmit"
    @cancel="handleCancel"
  >
    <a-form ref="formRef" :model="formState" :rules="rules" layout="vertical" class="knowledge-modal-form">
      <!-- 上传模式显示拖拽选区 -->
      <a-form-item v-if="!isEdit" label="文档文件（PDF / TXT / MD，上限 10MB）" required>
        <a-upload-dragger
          :file-list="fileList"
          accept=".pdf,.txt,.md"
          :max-count="1"
          :before-upload="handleBeforeUpload"
          @remove="handleRemoveFile"
        >
          <p class="ant-upload-drag-icon">
            <InboxOutlined />
          </p>
          <p class="ant-upload-text">点击或拖拽文件到此区域</p>
          <p class="ant-upload-hint">支持标准医学指南、科普说明书 PDF / Markdown / 纯文本</p>
        </a-upload-dragger>
      </a-form-item>

      <a-form-item label="文档标题" name="title">
        <a-input v-model:value="formState.title" placeholder="请输入文档标题" allow-clear />
      </a-form-item>

      <a-row :gutter="16">
        <a-col :span="12">
          <a-form-item label="医学分类" name="category">
            <a-select
              v-model:value="formState.category"
              :options="KNOWLEDGE_CATEGORY_OPTIONS"
              placeholder="请选择分类"
            />
          </a-form-item>
        </a-col>
        <a-col :span="12">
          <a-form-item label="内容版本号" name="version">
            <a-input v-model:value="formState.version" placeholder="例如 v1.0" />
          </a-form-item>
        </a-col>
      </a-row>

      <a-row :gutter="16">
        <a-col :span="12">
          <a-form-item label="权威出处 / 指南来源" name="source">
            <a-input v-model:value="formState.source" placeholder="如：国家基层高血压防治指南" allow-clear />
          </a-form-item>
        </a-col>
        <a-col :span="12">
          <a-form-item label="审校状态" name="reviewStatus">
            <a-select
              v-model:value="formState.reviewStatus"
              :options="KNOWLEDGE_REVIEW_STATUS_OPTIONS"
              placeholder="请选择审校状态"
            />
          </a-form-item>
        </a-col>
      </a-row>

      <a-form-item v-if="!isEdit" label="上传后自动触发向量化入库">
        <a-space align="center">
          <a-switch
            v-model:checked="formState.autoIndex"
            :disabled="autoIndexDisabled"
            checked-children="是"
            un-checked-children="否"
          />
          <span v-if="autoIndexDisabled" class="archive-tip">
            已归档文档不参与新召回，暂不支持自动入库
          </span>
        </a-space>
      </a-form-item>
    </a-form>
  </a-modal>
</template>

<style scoped lang="less">
.knowledge-modal-form {
  padding-top: 8px;
}

.archive-tip {
  font-size: 12px;
  color: #86909c;
}
</style>
