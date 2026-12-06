-- ============================================================
-- 在线专家头像初始化迁移脚本 | 版本: V10
-- 说明: 为预置在线专家（id=1..10）配置本机图库上传至 OSS 的高清动漫/萌宠头像；
--       遵循迁移不可篡改原则，不回改历史 V7 种子脚本，第 10 位专家轮换复用 01 号头像。
-- ============================================================
UPDATE `expert_profile`
SET `avatar_url` = CASE `id`
    WHEN 1 THEN 'https://ai-health-one.oss-cn-beijing.aliyuncs.com/avatars/experts/expert-avatar-01.jpg'
    WHEN 2 THEN 'https://ai-health-one.oss-cn-beijing.aliyuncs.com/avatars/experts/expert-avatar-02.jpg'
    WHEN 3 THEN 'https://ai-health-one.oss-cn-beijing.aliyuncs.com/avatars/experts/expert-avatar-03.jpg'
    WHEN 4 THEN 'https://ai-health-one.oss-cn-beijing.aliyuncs.com/avatars/experts/expert-avatar-04.jpg'
    WHEN 5 THEN 'https://ai-health-one.oss-cn-beijing.aliyuncs.com/avatars/experts/expert-avatar-05.jpg'
    WHEN 6 THEN 'https://ai-health-one.oss-cn-beijing.aliyuncs.com/avatars/experts/expert-avatar-06.jpg'
    WHEN 7 THEN 'https://ai-health-one.oss-cn-beijing.aliyuncs.com/avatars/experts/expert-avatar-07.jpg'
    WHEN 8 THEN 'https://ai-health-one.oss-cn-beijing.aliyuncs.com/avatars/experts/expert-avatar-08.jpg'
    WHEN 9 THEN 'https://ai-health-one.oss-cn-beijing.aliyuncs.com/avatars/experts/expert-avatar-09.jpg'
    WHEN 10 THEN 'https://ai-health-one.oss-cn-beijing.aliyuncs.com/avatars/experts/expert-avatar-01.jpg'
    ELSE `avatar_url`
END
WHERE `id` BETWEEN 1 AND 10
  AND (`avatar_url` IS NULL OR `avatar_url` = '');
