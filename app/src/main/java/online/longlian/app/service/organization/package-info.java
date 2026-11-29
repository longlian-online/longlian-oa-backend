/**
 * 跨端组织成员关系与成员有效提交统计领域。
 * <p>
 * 对外入口：
 * <ul>
 *   <li>{@link OrganizationMembershipService} - 组织成员身份、角色与管理员列表查询</li>
 *   <li>{@link MemberSubmissionStatisticsService} - 维护成员有效提交次数与最近提交时间</li>
 * </ul>
 * 包内其余非 {@code public} 类型为域内协作实现，不供跨域直接调用。
 */
package online.longlian.app.service.organization;
