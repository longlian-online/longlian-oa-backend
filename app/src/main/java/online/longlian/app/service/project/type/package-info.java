/**
 * 企划类型与类型自定义表单领域。
 * <p>
 * 对外入口：
 * <ul>
 *   <li>{@link ProjectTypeService} - 企划类型维护入口</li>
 *   <li>{@link ProjectTypeCustomFormService} - 企划类型自定义表单读取与编辑</li>
 *   <li>{@link ProjectTypePresetFieldService} - 删除预设字段时清理类型表单引用</li>
 * </ul>
 * 包内其余非 {@code public} 类型为域内协作实现，不供跨域直接调用。
 */
package online.longlian.app.service.project.type;
