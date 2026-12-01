/**
 * 流程模板领域：组织流程模板及节点维护与引用计数管理。
 * <p>
 * 对外入口：
 * <ul>
 *   <li>{@link TaskTemplateService} - 流程模板 CRUD 与状态管理入口</li>
 * </ul>
 * 包内其余非 {@code public} 类型为域内协作实现，不供跨域直接调用。
 */
package online.longlian.app.service.workflow.template;
