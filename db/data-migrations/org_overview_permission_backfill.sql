-- 为存量组织的默认「组织管理员」角色补绑新增的 org:overview（协作概况）权限。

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
