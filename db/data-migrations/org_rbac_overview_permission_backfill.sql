-- 在 org_rbac_backfill.sql 创建默认「组织管理员」角色之后幂等补绑 org:overview（协作概况）权限，
-- 修复原 org_overview_permission_backfill.sql 因字典序早于 org_rbac_backfill.sql 而在旧库升级时漏补的问题。

INSERT IGNORE INTO `org_role_permission` (`id`, `org_id`, `role_id`, `permission_code`)
SELECT
    CAST(CONV(SUBSTRING(MD5(CONCAT('default-org-admin-role-perm:', role.id, ':org:overview')), 1, 15), 16, 10) AS UNSIGNED) AS id,
    role.org_id AS org_id,
    role.id AS role_id,
    'org:overview' AS permission_code
FROM `org_role` AS role
WHERE role.name = '组织管理员'
  AND role.description = '默认组织管理员角色，拥有全部组织管理权限'
  AND role.deleted_at IS NULL;
