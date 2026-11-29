/**
 * 一次性密码与邀请码基础设施：邮箱验证码、建组/入组邀请码策略与频控校验。
 * <p>
 * 对外入口：
 * <ul>
 *   <li>{@link OTPServiceFactory} - 按类型获取一次性密码策略</li>
 *   <li>{@link OneTimePasswordService} - 一次性密码持久化与核销</li>
 *   <li>{@link OTPStrategyService} - 一次性密码策略扩展接口</li>
 * </ul>
 * 包内其余非 {@code public} 类型为域内协作实现，不供跨域直接调用。
 */
package online.longlian.app.infra.otp;
