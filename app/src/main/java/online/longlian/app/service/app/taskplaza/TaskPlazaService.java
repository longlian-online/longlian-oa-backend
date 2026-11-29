package online.longlian.app.service.app.taskplaza;

import online.longlian.app.pojo.bo.workflow.plaza.TaskPlazaKeysetParamsBO;
import online.longlian.app.pojo.bo.workflow.plaza.TaskPlazaKeysetResultBO;
import online.longlian.app.pojo.bo.workflow.plaza.TaskPlazaParamsBO;
import online.longlian.app.pojo.bo.workflow.plaza.PlazaProjectGroupResultBO;
import online.longlian.app.pojo.bo.common.PageResultBO;

/**
 * 任务广场（缺人任务）服务接口。
 * <p>
 * 汇总当前组织内所有「缺人」的任务实例，按企划分页分组返回：
 * <ul>
 *   <li>缺人 = 实例处于 PENDING（待接取）且无接取人；</li>
 *   <li>ALL 包含所有阶段，CURRENT 仅包含条目首个未完成阶段；</li>
 *   <li>仅统计进行中（IN_PROGRESS）条目与进行中、启用的企划。</li>
 * </ul>
 */
public interface TaskPlazaService {

    /**
     * 分页查询缺人任务，按企划分组。
     *
     * @param params 查询参数（组织、关键词、类型、排序、分页）
     * @return 按企划分组的缺人任务分页结果，total 为缺人企划数
     */
    PageResultBO<PlazaProjectGroupResultBO> getTaskPlaza(TaskPlazaParamsBO params);

    /**
     * 缺人任务的键集分页：筛选语义与 {@link #getTaskPlaza(TaskPlazaParamsBO)} 一致，
     * 按企划 (updated_at, id) 升序取 limit+1 组判定 hasMore。供开放面顺序翻页使用。
     */
    TaskPlazaKeysetResultBO getTaskPlazaKeyset(TaskPlazaKeysetParamsBO params);
}
