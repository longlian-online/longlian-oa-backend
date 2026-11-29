/**
 * 文件存储基础设施：资源生命周期、预签名上传、CDN/本地签名读取、弃置与定时清理。
 * <p>
 * 对外入口：
 * <ul>
 *   <li>{@link ResourceService} - 文件资源创建、激活与签名读取统一入口</li>
 *   <li>{@link ResourceDeprecationService} - 资源引用弃置标记与查询</li>
 *   <li>{@link UnboundResourceCleanupService} - 未绑定/已废弃资源回收与大小核对</li>
 *   <li>{@link ImageResizePreset} - 图片缩放预设（AVATAR / THUMBNAIL / COVER）</li>
 *   <li>{@link StorageService} - 底层对象存储策略接口（COS / OSS / Local / Null）</li>
 * </ul>
 * 包内其余非 {@code public} 类型为域内协作实现，不供跨域直接调用。
 */
package online.longlian.app.infra.storage;
