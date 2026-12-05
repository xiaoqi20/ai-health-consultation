<script setup lang="ts">
/**
 * RAG 医学知识库文档详情抽屉
 */
import { computed } from 'vue';
import { SyncOutlined } from '@ant-design/icons-vue';
import {
  KNOWLEDGE_INDEX_STATUS_META,
  KNOWLEDGE_REVIEW_STATUS_META,
} from '/@/constants/business/knowledge-const';
import type { RagKnowledgeDoc } from '/@/api/business/knowledge-api';

const props = withDefaults(
  defineProps<{
    /** 是否展开抽屉 */
    open: boolean;
    /** 当前查看的知识库文档 */
    doc?: RagKnowledgeDoc | null;
    /** 当前文档是否正在提交入库请求 */
    reindexing?: boolean;
  }>(),
  {
    doc: null,
    reindexing: false,
  }
);

const emit = defineEmits<{
  /** 同步抽屉显隐 */
  (event: 'update:open', value: boolean): void;
  /** 触发重建索引 */
  (event: 'reindex', doc: RagKnowledgeDoc): void;
  /** 转入编辑弹窗 */
  (event: 'edit', doc: RagKnowledgeDoc): void;
}>();

/** 索引状态展示信息 */
const indexMeta = computed(() => {
  if (!props.doc) {
    return null;
  }
  return KNOWLEDGE_INDEX_STATUS_META[props.doc.indexStatus];
});

/** 审校状态展示信息 */
const reviewMeta = computed(() => {
  if (!props.doc) {
    return null;
  }
  return KNOWLEDGE_REVIEW_STATUS_META[props.doc.reviewStatus];
});

/** 是否禁用入库按钮 */
const reindexDisabled = computed(() => {
  if (!props.doc) {
    return true;
  }
  return (
    props.reindexing ||
    props.doc.indexStatus === 'INDEXING' ||
    props.doc.reviewStatus === 'ARCHIVED'
  );
});

/**
 * 关闭详情抽屉
 */
function handleClose(): void {
  emit('update:open', false);
}
</script>

<template>
  <a-drawer
    :open="props.open"
    :title="props.doc?.title ?? '文档详情'"
    width="560px"
    @close="handleClose"
  >
    <template v-if="props.doc">
      <a-alert
        v-if="props.doc.indexStatus === 'INDEXING'"
        type="info"
        show-icon
        message="文档正在后台解析切分并写入向量索引，状态将自动刷新，您可先继续其他操作。"
        class="detail-error-alert"
      />

      <a-alert
        v-else-if="props.doc.indexStatus === 'FAILED' && props.doc.errorMsg"
        type="error"
        show-icon
        :message="props.doc.errorMsg"
        class="detail-error-alert"
      />

      <a-alert
        v-else-if="props.doc.reviewStatus === 'ARCHIVED'"
        type="warning"
        show-icon
        message="该文档已归档，不参与新召回；如需重新入库请先编辑调整审校状态。"
        class="detail-error-alert"
      />

      <a-descriptions :column="2" bordered size="small">
        <a-descriptions-item label="文档标题" :span="2">
          {{ props.doc.title }}
        </a-descriptions-item>
        <a-descriptions-item label="医学分类">
          <a-tag color="blue">{{ props.doc.category }}</a-tag>
        </a-descriptions-item>
        <a-descriptions-item label="内容版本">
          {{ props.doc.version }}
        </a-descriptions-item>
        <a-descriptions-item label="权威出处" :span="2">
          {{ props.doc.source || '未填写' }}
        </a-descriptions-item>
        <a-descriptions-item label="原始文件">
          {{ props.doc.fileName }}
        </a-descriptions-item>
        <a-descriptions-item label="文件格式">
          {{ props.doc.fileExt.toUpperCase() }}
        </a-descriptions-item>
        <a-descriptions-item label="向量状态">
          <a-tag v-if="indexMeta" :color="indexMeta.color">
            <template v-if="props.doc.indexStatus === 'INDEXING'" #icon>
              <SyncOutlined spin />
            </template>
            {{ indexMeta.label }}
          </a-tag>
        </a-descriptions-item>
        <a-descriptions-item label="切片总数">
          <span class="tabular-nums">{{ props.doc.chunkCount }} 段</span>
        </a-descriptions-item>
        <a-descriptions-item label="审校状态">
          <a-tag v-if="reviewMeta" :color="reviewMeta.color">{{ reviewMeta.label }}</a-tag>
        </a-descriptions-item>
        <a-descriptions-item label="生效时间">
          {{ props.doc.effectiveAt || '待生效' }}
        </a-descriptions-item>
        <a-descriptions-item label="创建时间">
          {{ props.doc.createdAt }}
        </a-descriptions-item>
        <a-descriptions-item label="最近更新">
          {{ props.doc.updatedAt }}
        </a-descriptions-item>
      </a-descriptions>
    </template>

    <template #footer>
      <a-space v-if="props.doc" class="drawer-footer-actions">
        <a-button @click="handleClose">关闭</a-button>
        <a-button
          :loading="props.reindexing"
          :disabled="reindexDisabled"
          @click="emit('reindex', props.doc)"
        >
          {{
            props.doc.indexStatus === 'INDEXING'
              ? '后台入库中'
              : props.doc.indexStatus === 'INDEXED'
                ? '重建向量索引'
                : '立即向量入库'
          }}
        </a-button>
        <a-button type="primary" @click="emit('edit', props.doc)">编辑信息</a-button>
      </a-space>
    </template>
  </a-drawer>
</template>

<style scoped lang="less">
.detail-error-alert {
  margin-bottom: 16px;
}

.drawer-footer-actions {
  display: flex;
  justify-content: flex-end;
  width: 100%;
}
</style>
