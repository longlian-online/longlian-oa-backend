package online.longlian.app.service.app.taskinstance;

import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.ItemMapper;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.mapper.TaskSubmissionMapper;
import online.longlian.app.pojo.bo.app.taskinstance.ItemStageNodeStatusBO;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.common.enumeration.Status;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskInstanceReadSupportTest {

    @Mock
    private TaskInstanceMapper taskInstanceMapper;
    @Mock
    private TaskSubmissionMapper taskSubmissionMapper;
    @Mock
    private ItemMapper itemMapper;
    @Mock
    private ProjectMapper projectMapper;

    private TaskInstanceReadSupport support;

    @BeforeEach
    void setUp() {
        support = new TaskInstanceReadSupport(taskInstanceMapper, taskSubmissionMapper, itemMapper, projectMapper);
    }

    @Test
    void requireOrgVisibleInstance_validatesChainAndHidesForeignOrg() {
        TaskInstance inst = TaskInstance.builder().id(1L).itemId(2L).projectId(3L).build();
        Item item = Item.builder().id(2L).projectId(3L).build();
        Project enabled = Project.builder().id(3L).orgId(10L).resourceStatus(Status.ENABLED).build();
        when(taskInstanceMapper.selectById(1L)).thenReturn(inst);
        when(itemMapper.selectById(2L)).thenReturn(item);
        when(projectMapper.selectById(3L)).thenReturn(enabled);

        assertThat(support.requireOrgVisibleInstance(1L, 10L)).isSameAs(inst);

        assertThatThrownBy(() -> support.requireOrgVisibleInstance(1L, 99L))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ResultCode.DATA_NOT_EXIT.getCode()));

        when(taskInstanceMapper.selectById(404L)).thenReturn(null);
        assertThatThrownBy(() -> support.requireOrgVisibleInstance(404L, 10L))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ResultCode.DATA_NOT_EXIT.getCode()));
    }

    @Test
    void loadTaskMetadata_aggregatesTitlesSlotAndCount() {
        TaskInstance inst = TaskInstance.builder().id(1L).itemId(2L).projectId(3L).itemTaskNodeId(4L).build();
        when(taskInstanceMapper.selectById(1L)).thenReturn(inst);
        when(itemMapper.selectById(2L)).thenReturn(Item.builder().id(2L).title("第1话").build());
        when(projectMapper.selectById(3L)).thenReturn(Project.builder().id(3L).title("测试企划").build());
        ItemStageNodeStatusBO node = new ItemStageNodeStatusBO();
        node.setItemId(2L);
        node.setNodeId(4L);
        node.setNodeName("翻译");
        node.setSort(1);
        node.setParallelSort(1);
        when(taskInstanceMapper.selectItemStageNodeStatuses(List.of(2L))).thenReturn(List.of(node));
        when(taskSubmissionMapper.countByTaskInstanceId(1L)).thenReturn(3L);

        TaskInstanceReadSupport.TaskMetadata meta = support.loadTaskMetadata(1L);
        assertThat(meta.itemTitle()).isEqualTo("第1话");
        assertThat(meta.projectTitle()).isEqualTo("测试企划");
        assertThat(meta.submissionCount()).isEqualTo(3L);
        assertThat(meta.slot().slotIndex()).isEqualTo(1);
    }

    @Test
    void requireLatestSubmissionVersionNoForUpdate_returnsVersionOrThrows() {
        when(taskSubmissionMapper.selectLatestVersionNoForUpdate(1L)).thenReturn(5);
        assertThat(support.requireLatestSubmissionVersionNoForUpdate(1L)).isEqualTo(5);

        when(taskSubmissionMapper.selectLatestVersionNoForUpdate(2L)).thenReturn(null);
        assertThatThrownBy(() -> support.requireLatestSubmissionVersionNoForUpdate(2L))
                .isInstanceOf(AppException.class)
                .hasMessage("提交记录缺失");
    }
}
