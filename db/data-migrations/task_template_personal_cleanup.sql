-- 个人任务模板功能已下线：清理企划对个人模板的默认引用，并逻辑删除存量个人模板及其节点。
-- 历史 item_task_flow 保留原记录作为溯源，不做改写。
UPDATE project p
INNER JOIN task_template t ON t.id = p.default_task_template_id
SET p.default_task_template_id = NULL,
    p.updated_at = NOW()
WHERE t.scope = 1
  AND p.default_task_template_id IS NOT NULL;

UPDATE task_template_node n
INNER JOIN task_template t ON t.id = n.task_template_id
SET n.deleted_at = NOW(),
    n.updated_at = NOW()
WHERE t.scope = 1
  AND n.deleted_at IS NULL;

UPDATE task_template
SET deleted_at = NOW(),
    updated_at = NOW()
WHERE scope = 1
  AND deleted_at IS NULL;
