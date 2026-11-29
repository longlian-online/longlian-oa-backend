/**
 * 项目任务流领域：从模板/草稿初始化工作流、查询与并发安全编辑规划。
 * <p>
 * 对外入口：
 * <ul>
 *   <li>{@link ItemTaskFlowService} - 项目任务流查询与保存入口</li>
 *   <li>{@link ItemTaskFlowInitializer} - 创建项目时初始化任务流、节点与任务实例</li>
 * </ul>
 * 包内其余非 {@code public} 类型为域内协作实现，不供跨域直接调用。
 */
package online.longlian.app.service.workflow.flow;
