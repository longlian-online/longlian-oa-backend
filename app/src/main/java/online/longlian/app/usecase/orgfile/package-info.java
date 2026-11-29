/**
 * 组织文件聚合用例：按企划类型/企划/项目/任务双视图浏览、递归展开下载与批量弃置。
 * <p>
 * 对外入口：
 * <ul>
 *   <li>{@link OrgFileService} - 对外门面入口（浏览、下载、展开、弃置）</li>
 * </ul>
 * 包内其余非 {@code public} 类型为域内协作实现，不供跨域直接调用。
 */
package online.longlian.app.usecase.orgfile;
