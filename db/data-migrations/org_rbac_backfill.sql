-- 初始化组织管理端 RBAC 初始权限，并为存量组织创建默认「组织管理员」角色、迁移既有 ORG_ADMIN 成员。

INSERT IGNORE INTO `org_permission` (`id`, `code`, `name`, `group_name`, `description`, `sort_order`, `status`) VALUES
  (1,  'org:projects',          '企划管理',       '内容与配置', '管理本组织企划列表与启停状态',                 10,  1),
  (2,  'org:files',             '文件管理',       '内容与配置', '浏览、批量下载与弃置组织提交文件',             20,  1),
  (3,  'org:project-types',     '企划类型管理',   '内容与配置', '维护组织企划类型与自定义表单',                 30,  1),
  (4,  'org:preset-tags',       '预制标签管理',   '内容与配置', '维护组织预制标签',                             40,  1),
  (5,  'org:preset-fields',     '表单字段管理',   '内容与配置', '维护组织预置表单字段',                         50,  1),
  (6,  'org:members',           '成员管理',       '成员与审核', '查看成员列表、任务统计与启停普通成员',         60,  1),
  (7,  'org:invites',           '邀请码管理',     '成员与审核', '查看、生成与吊销组织邀请码',                   70,  1),
  (8,  'org:applications',      '入组申请审核',   '成员与审核', '查看并审核成员入组申请',                       80,  1),
  (9,  'org:deletion-requests', '删除请求审核',   '成员与审核', '查看并审核企划与项目删除申请',                 90,  1),
  (10, 'org:tasks',             '原子任务管理',   '流程与组织', '维护组织原子任务定义',                         100, 1),
  (11, 'org:workflows',         '工作流模板管理', '流程与组织', '维护组织工作流模板',                           110, 1),
  (12, 'org:webhooks',          'Webhook 管理',   '流程与组织', '维护组织 Webhook 订阅与投递重放',              120, 1),
  (13, 'org:settings',          '组织设置',       '流程与组织', '修改组织名称、头像与简介',                     130, 1),
  (14, 'org:planning-override', '企划代管',       '企划协作',   '用户端跨企划代管（打回、分配、代提交、标记完成等）', 140, 1);

-- 为每个尚未拥有「组织管理员」角色的存量组织创建默认角色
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

-- 为默认「组织管理员」角色绑定全部已启用权限
INSERT IGNORE INTO `org_role_permission` (`id`, `org_id`, `role_id`, `permission_id`)
SELECT
    CAST(CONV(SUBSTRING(MD5(CONCAT('default-org-admin-role-perm:', role.id, ':', perm.id)), 1, 15), 16, 10) AS UNSIGNED) AS id,
    role.org_id AS org_id,
    role.id AS role_id,
    perm.id AS permission_id
FROM `org_role` AS role
INNER JOIN `org_permission` AS perm
    ON perm.status = 1
    AND perm.deleted_at IS NULL
WHERE role.name = '组织管理员'
  AND role.deleted_at IS NULL;

-- 将存量 ORG_ADMIN 成员绑定到本组织默认「组织管理员」角色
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

-- 迁移完成后将存量 ORG_ADMIN 成员的 org_role 收敛为 ORG_USER
UPDATE `organization_member`
SET `org_role` = 'ORG_USER'
WHERE `org_role` = 'ORG_ADMIN'
  AND `deleted_at` IS NULL;
