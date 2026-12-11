-- 生产环境清理已废弃的 4 张历史冻结 RBAC 表（由运维审核后手动执行）。
-- prod 环境 Atlas 配置 diff.skip 跳过删表，需通过本脚本显式清理。
DROP TABLE IF EXISTS `user_role`;
DROP TABLE IF EXISTS `role_permission`;
DROP TABLE IF EXISTS `role`;
DROP TABLE IF EXISTS `permission`;
