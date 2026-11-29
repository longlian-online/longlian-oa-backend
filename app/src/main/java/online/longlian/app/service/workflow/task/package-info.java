/**
 * 任务实例核心领域：任务查询/详情、草稿暂存与状态机流转（接取/分配/放弃/提交/代提交/打回/重置）。
 * <p>
 * 对外入口：
 * <ul>
 *   <li>{@link TaskInstanceService} - 任务实例查询、草稿与状态流转统一入口</li>
 *   <li>{@link TaskInstanceReadSupport} - 供 OpenAPI 等跨层复用的任务只读聚合支撑</li>
 *   <li>{@link ProjectMemberSubmissionStats} - 企划成员有效提交统计辅助</li>
 * </ul>
 * 包内其余非 {@code public} 类型为域内协作实现，不供跨域直接调用。
 */
package online.longlian.app.service.workflow.task;
