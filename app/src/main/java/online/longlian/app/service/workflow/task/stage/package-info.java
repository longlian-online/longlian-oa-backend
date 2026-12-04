/**
 * 任务阶段共享纯规则：阶段前置解锁判定与并行槽位标签计算。
 * <p>
 * 对外入口：
 * <ul>
 *   <li>{@link StageUnlockPolicy} - 判断任务前置阶段是否全部完成</li>
 *   <li>{@link SlotLabels} - 并行任务槽位标签计算</li>
 * </ul>
 * 包内其余非 {@code public} 类型为域内协作实现，不供跨域直接调用。
 */
package online.longlian.app.service.workflow.task.stage;
