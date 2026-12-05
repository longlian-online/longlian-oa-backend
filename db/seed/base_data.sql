-- 部署基础数据。当前初始化管理端账号（root / 123456）与组织管理端初始权限目录。
-- 后续部署所需的基础配置统一追加到此文件；已有记录不会被覆盖。
INSERT IGNORE INTO `admin` (`id`, `username`, `password`, `role`, `last_login_at`, `created_at`, `updated_at`, `deleted_at`) VALUES ('1', 'root', '$2y$10$x1expS7FECBmkKNkA6ZEeOAWFXn3zFXkcPoHF6JL.xe.wbCEzI2l2', 'root', '2026-06-09 00:00:00', '2026-06-10 00:00:00', '2026-06-10 00:00:00', NULL);

-- 组织管理端第一版初始权限定义（13 个管理端页面 + 1 个企划代管权限）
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
