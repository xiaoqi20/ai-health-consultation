/**
 * 语音医疗热词分类常量、下拉选项与标签样式映射
 */
import type { SelectOptionItem, StatusMeta } from './knowledge-const';

/** 语音医疗热词分类编码 */
export type VoiceHotwordCategory = 'DRUG' | 'SYMPTOM' | 'EXAM' | 'DEPARTMENT';

/** 分类下拉选项 */
export const VOICE_HOTWORD_CATEGORY_OPTIONS: SelectOptionItem<VoiceHotwordCategory>[] = [
  { value: 'DRUG', label: '药品' },
  { value: 'SYMPTOM', label: '症状' },
  { value: 'EXAM', label: '检查' },
  { value: 'DEPARTMENT', label: '科室' },
];

/** 分类标签展示映射 */
export const VOICE_HOTWORD_CATEGORY_META: Record<VoiceHotwordCategory, StatusMeta> = {
  DRUG: { label: '药品', color: 'blue' },
  SYMPTOM: { label: '症状', color: 'orange' },
  EXAM: { label: '检查', color: 'green' },
  DEPARTMENT: { label: '科室', color: 'purple' },
};
