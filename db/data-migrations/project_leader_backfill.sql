-- 历史企划默认由创建人担任负责人。
UPDATE project
SET leader_id = creator_id
WHERE leader_id = 0;
