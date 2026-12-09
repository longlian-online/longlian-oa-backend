package online.longlian.app.service.workflow.item;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import online.longlian.app.mapper.BaseTaskMapper;
import online.longlian.app.mapper.ItemTaskNodeMapper;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.pojo.entity.BaseTask;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.app.pojo.bo.workflow.item.ProjectItemListResultBO;
import online.longlian.common.enumeration.ItemNodeState;
import online.longlian.common.enumeration.TaskInstanceStatus;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ItemAssemblerTest {

    @Mock
    private ItemTaskNodeMapper itemTaskNodeMapper;
    @Mock
    private TaskInstanceMapper taskInstanceMapper;
    @Mock
    private BaseTaskMapper baseTaskMapper;

    private ItemAssembler assembler;

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), ItemTaskNode.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), TaskInstance.class);
        assembler = new ItemAssembler(itemTaskNodeMapper, taskInstanceMapper, baseTaskMapper);
    }

    @Test
    void assembleList_emptyList_returnsEmpty() {
        assertThat(assembler.assembleList(Collections.emptyList())).isEmpty();
        verify(itemTaskNodeMapper, never()).selectList(any());
        verify(taskInstanceMapper, never()).selectList(any());
        verify(baseTaskMapper, never()).selectBatchIds(any());
    }

    @Test
    void assembleList_nodeWithoutInstances_isLocked() {
        when(itemTaskNodeMapper.selectList(any())).thenReturn(List.of(
                ItemTaskNode.builder().id(10L).itemId(1L).baseTaskId(100L).name("锁定").sort(1).parallelSort(1).build()));
        when(taskInstanceMapper.selectList(any())).thenReturn(List.of());
        when(baseTaskMapper.selectBatchIds(List.of(100L))).thenReturn(List.of(
                BaseTask.builder().id(100L).name("翻译").icon("Languages").color("violet").build()));

        List<ProjectItemListResultBO> result = assembler.assembleList(List.of(
                Item.builder().id(1L).title("项目").build()));

        assertThat(result).singleElement().satisfies(item ->
                assertThat(item.getNodes()).singleElement().satisfies(node -> {
                    assertThat(node.getTaskInstanceId()).isNull();
                    assertThat(node.getBaseTaskId()).isEqualTo(100L);
                    assertThat(node.getState()).isEqualTo(ItemNodeState.LOCKED);
                    assertThat(node.getTaskStatus()).isNull();
                    assertThat(node.getRevision()).isNull();
                    assertThat(node.getBaseTaskIcon()).isEqualTo("Languages");
                    assertThat(node.getBaseTaskColor()).isEqualTo("violet");
                }));
    }

    @Test
    void assembleList_exposesPendingClaimedAndCompletedTaskStatus() {
        when(itemTaskNodeMapper.selectList(any())).thenReturn(List.of(
                ItemTaskNode.builder().id(10L).itemId(1L).baseTaskId(200L).name("图源").sort(1).parallelSort(1).build(),
                ItemTaskNode.builder().id(11L).itemId(1L).baseTaskId(201L).name("翻译").sort(2).parallelSort(1).build(),
                ItemTaskNode.builder().id(12L).itemId(1L).baseTaskId(202L).name("校对").sort(3).parallelSort(1).build()));
        when(taskInstanceMapper.selectList(any())).thenReturn(List.of(
                TaskInstance.builder().id(100L).itemTaskNodeId(10L).status(TaskInstanceStatus.COMPLETED).revision(3L).build(),
                TaskInstance.builder().id(101L).itemTaskNodeId(11L).status(TaskInstanceStatus.CLAIMED).revision(1L).build(),
                TaskInstance.builder().id(102L).itemTaskNodeId(12L).status(TaskInstanceStatus.PENDING).revision(null).build()));
        when(baseTaskMapper.selectBatchIds(List.of(200L, 201L, 202L))).thenReturn(List.of());

        List<ProjectItemListResultBO> result = assembler.assembleList(List.of(
                Item.builder().id(1L).title("项目").build()));

        assertThat(result).singleElement().satisfies(item ->
                assertThat(item.getNodes()).satisfiesExactly(
                        node -> {
                            assertThat(node.getTaskInstanceId()).isEqualTo(100L);
                            assertThat(node.getBaseTaskId()).isEqualTo(200L);
                            assertThat(node.getState()).isEqualTo(ItemNodeState.COMPLETED);
                            assertThat(node.getTaskStatus()).isEqualTo(TaskInstanceStatus.COMPLETED);
                            assertThat(node.getRevision()).isEqualTo(3L);
                        },
                        node -> {
                            assertThat(node.getTaskInstanceId()).isEqualTo(101L);
                            assertThat(node.getBaseTaskId()).isEqualTo(201L);
                            assertThat(node.getState()).isEqualTo(ItemNodeState.IN_PROGRESS);
                            assertThat(node.getTaskStatus()).isEqualTo(TaskInstanceStatus.CLAIMED);
                            assertThat(node.getRevision()).isEqualTo(1L);
                        },
                        node -> {
                            assertThat(node.getTaskInstanceId()).isEqualTo(102L);
                            assertThat(node.getBaseTaskId()).isEqualTo(202L);
                            assertThat(node.getState()).isEqualTo(ItemNodeState.IN_PROGRESS);
                            assertThat(node.getTaskStatus()).isEqualTo(TaskInstanceStatus.PENDING);
                            assertThat(node.getRevision()).isEqualTo(0L);
                        }));
    }
}
