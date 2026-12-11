-- 将已迁移至组织自定义角色体系的存量 ORG_ADMIN 基础角色统一归为 ORG_USER。
-- 前置迁移 org_rbac_backfill.sql 已将存量 ORG_ADMIN 成员绑定至默认「组织管理员」角色。
UPDATE `organization_member`
SET `org_role` = 'ORG_USER'
WHERE `org_role` = 'ORG_ADMIN';
