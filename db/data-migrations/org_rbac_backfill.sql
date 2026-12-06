-- 为存量组织创建默认「组织管理员」角色、绑定内置全部组织管理权限，并迁移既有 ORG_ADMIN 成员。

INSERT INTO `org_role` (`id`, `org_id`, `name`, `description`)
SELECT
    CAST(CONV(SUBSTRING(MD5(CONCAT('default-org-admin-role:', org.id)), 1, 15), 16, 10) AS UNSIGNED) AS id,
    org.id AS org_id,
    '组织管理员' AS name,
    '默认组织管理员角色，拥有全部组织管理权限' AS description
FROM `organization` AS org
LEFT JOIN `org_role` AS existing
    ON existing.org_id = org.id
    AND existing.name = '组织管理员'
    AND existing.deleted_at IS NULL
WHERE org.deleted_at IS NULL
  AND existing.id IS NULL;

INSERT IGNORE INTO `org_role_permission` (`id`, `org_id`, `role_id`, `permission_code`)
SELECT
    CAST(CONV(SUBSTRING(MD5(CONCAT('default-org-admin-role-perm:', role.id, ':', perms.code)), 1, 15), 16, 10) AS UNSIGNED) AS id,
    role.org_id AS org_id,
    role.id AS role_id,
    perms.code AS permission_code
FROM `org_role` AS role
INNER JOIN (
    SELECT 'org:projects' AS code
    UNION ALL SELECT 'org:files'
    UNION ALL SELECT 'org:project-types'
    UNION ALL SELECT 'org:preset-tags'
    UNION ALL SELECT 'org:preset-fields'
    UNION ALL SELECT 'org:members'
    UNION ALL SELECT 'org:invites'
    UNION ALL SELECT 'org:applications'
    UNION ALL SELECT 'org:deletion-requests'
    UNION ALL SELECT 'org:tasks'
    UNION ALL SELECT 'org:workflows'
    UNION ALL SELECT 'org:webhooks'
    UNION ALL SELECT 'org:settings'
    UNION ALL SELECT 'org:planning-override'
) AS perms
WHERE role.name = '组织管理员'
  AND role.deleted_at IS NULL;

INSERT IGNORE INTO `org_member_role` (`id`, `org_id`, `member_id`, `role_id`)
SELECT
    CAST(CONV(SUBSTRING(MD5(CONCAT('default-org-admin-member-role:', member.id, ':', role.id)), 1, 15), 16, 10) AS UNSIGNED) AS id,
    member.org_id AS org_id,
    member.id AS member_id,
    role.id AS role_id
FROM `organization_member` AS member
INNER JOIN `org_role` AS role
    ON role.org_id = member.org_id
    AND role.name = '组织管理员'
    AND role.deleted_at IS NULL
WHERE member.org_role = 'ORG_ADMIN'
  AND member.deleted_at IS NULL;

UPDATE `organization_member`
SET `org_role` = 'ORG_USER'
WHERE `org_role` = 'ORG_ADMIN'
  AND `deleted_at` IS NULL;
