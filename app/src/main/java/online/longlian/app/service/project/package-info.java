/**
 * 企划核心领域：企划 CRUD、企划附件、默认工作流与分工预设、成员查询及跨模块复用的企划权限与可见性策略。
 * <p>
 * 对外入口：
 * <ul>
 *   <li>{@link ProjectService} - 企划读写与成员查询入口</li>
 *   <li>{@link ProjectLookupService} - 跨类型企划标题快速定位入口</li>
 *   <li>{@link ProjectAttachmentService} - 企划附件管理与下载签发</li>
 *   <li>{@link ProjectWorkflowPresetService} - 企划默认流程模板与固定组员分工管理</li>
 *   <li>{@link PlanningAccessPolicy} - 共享企划可见性、管理者权限与打回权限策略</li>
 * </ul>
 * 包内其余非 {@code public} 类型为域内协作实现，不供跨域直接调用。
 */
package online.longlian.app.service.project;
