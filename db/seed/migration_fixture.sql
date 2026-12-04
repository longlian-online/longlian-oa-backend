-- 增量迁移预演专用存量数据夹具（仅用于 CI 演练旧版库升级到新版 schema 与数据迁移，不用于生产）
-- 固定使用 900001+ ID 区间，避免与 base_data.sql 冲突；全部采用 INSERT IGNORE 保证可重复导入。

INSERT IGNORE INTO `organization` (`id`, `name`, `creator_id`, `status`) VALUES
  (900001, '迁移预演组织A', 900001, 1),
  (900002, '迁移预演组织B', 900002, 1);

INSERT IGNORE INTO `user` (`id`, `username`, `password`, `nickname`, `email`, `default_org_id`, `status`) VALUES
  (900001, 'rehearsal_owner', '$2y$10$x1expS7FECBmkKNkA6ZEeOAWFXn3zFXkcPoHF6JL.xe.wbCEzI2l2', '预演负责人', 'rehearsal_owner@example.com', 900001, 1),
  (900002, 'rehearsal_worker', '$2y$10$x1expS7FECBmkKNkA6ZEeOAWFXn3zFXkcPoHF6JL.xe.wbCEzI2l2', '预演成员', 'rehearsal_worker@example.com', 900001, 1);

INSERT IGNORE INTO `organization_member` (`id`, `org_id`, `user_id`, `org_role`, `status`) VALUES
  (900001, 900001, 900001, 'ORG_OWNER', 1),
  (900002, 900001, 900002, 'ORG_USER', 1),
  (900003, 900002, 900002, 'ORG_ADMIN', 1);

INSERT IGNORE INTO `base_task` (`id`, `org_id`, `name`, `description`, `meta_schema`, `status`, `creator_id`) VALUES
  (900001, 900001, '翻译', '预演原子任务-翻译', '[]', 1, 900001),
  (900002, 900001, '校对', '预演原子任务-校对', '[]', 1, 900001);

INSERT IGNORE INTO `project_type` (`id`, `org_id`, `name`, `status`, `creator_id`) VALUES
  (900001, 900001, '漫画', 1, 900001);

INSERT IGNORE INTO `project` (`id`, `org_id`, `type_id`, `title`, `metadata`, `status`, `resource_status`, `creator_id`) VALUES
  (900001, 900001, 900001, '预演存量企划-进行中', '{}', 1, 1, 900001),
  (900002, 900001, 900001, '预演存量企划-已完成', '{}', 2, 1, 900001);

INSERT IGNORE INTO `project_workshop` (`id`, `project_id`, `user_id`) VALUES
  (900001, 900001, 900001),
  (900002, 900001, 900002);

INSERT IGNORE INTO `item` (`id`, `project_id`, `title`, `sort`, `task_template_id`, `creator_id`, `status`) VALUES
  (900001, 900001, '第一话', 1, 0, 900001, 1),
  (900002, 900002, '完结篇', 1, 0, 900001, 2);

INSERT IGNORE INTO `item_task_flow` (`id`, `item_id`, `project_id`, `task_template_id`, `name`, `description`) VALUES
  (900001, 900001, 900001, 0, '标准流程', '预演任务流');

INSERT IGNORE INTO `item_task_node` (`id`, `item_task_flow_id`, `item_id`, `project_id`, `base_task_id`, `name`, `meta_schema`, `sort`, `parallel_sort`) VALUES
  (900001, 900001, 900001, 900001, 900001, '翻译', '[]', 1, 1),
  (900002, 900001, 900001, 900001, 900002, '校对', '[]', 2, 1);

INSERT IGNORE INTO `task_instance` (`id`, `project_id`, `item_id`, `item_task_node_id`, `task_flow_id`, `assignee_id`, `status`) VALUES
  (900001, 900001, 900001, 900001, 900001, 900002, 1),
  (900002, 900001, 900001, 900002, 900001, NULL, 0);

INSERT IGNORE INTO `task_submission` (`id`, `project_id`, `item_id`, `task_instance_id`, `item_task_node_id`, `submitter_id`, `version_no`) VALUES
  (900001, 900001, 900001, 900001, 900001, 900002, 1);

INSERT IGNORE INTO `resource` (`id`, `org_id`, `storage_type`, `storage_key`, `file_name`, `file_ext`, `file_size`, `file_mime`, `biz_type`, `biz_id`, `process_status`, `creator_id`) VALUES
  (900001, 900001, 1, 'avatar/rehearsal-900001.png', 'rehearsal.png', 'png', 128, 'image/png', 'avatar', 900001, 1, 900001);

INSERT IGNORE INTO `open_api_key` (`id`, `org_id`, `user_id`, `name`, `key_hash`) VALUES
  (900001, 900001, 900001, '预演密钥', '0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef');
