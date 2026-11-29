package online.longlian.app.usecase.orgfile;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.infra.storage.ResourceDeprecationService;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.app.mapper.ItemMapper;
import online.longlian.app.mapper.ItemTaskNodeMapper;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.mapper.ProjectTypeMapper;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.mapper.TaskSubmissionMapper;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.bo.common.ActivatedResourceReadResultBO;
import online.longlian.app.pojo.bo.common.ActivatedResourceResultBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileBatchTargetParamsBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileDiscardParamsBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileDownloadParamsBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileEntriesResultBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileExpansionParamsBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileExpansionResultBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileListParamsBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileTypeItemBO;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.ProjectType;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.pojo.entity.TaskSubmission;
import online.longlian.app.service.workflow.task.form.TaskFormService;
import online.longlian.common.enumeration.OrgFileBatchTargetKind;
import online.longlian.common.enumeration.OrgFileView;
import online.longlian.common.enumeration.StorageType;
import online.longlian.common.enumeration.TaskSubmissionStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrgFileCoverageTest {

    private static final String FILE_SCHEMA = """
            [{"key":"script","label":"译稿","type":"file","required":true,"options":[]}]""";

    @Mock
    private ProjectMapper projectMapper;
    @Mock
    private ProjectTypeMapper projectTypeMapper;
    @Mock
    private ItemMapper itemMapper;
    @Mock
    private ItemTaskNodeMapper itemTaskNodeMapper;
    @Mock
    private TaskInstanceMapper taskInstanceMapper;
    @Mock
    private TaskSubmissionMapper taskSubmissionMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private ResourceService resourceService;
    @Mock
    private ResourceDeprecationService resourceDeprecationService;
    @Mock
    private Clock clock;
    @Spy
    private TaskFormService taskFormService = new TaskFormService();

    private OrgFileTreeSupport tree;
    private OrgFileBrowseHandler browseHandler;
    private OrgFileDownloadHandler downloadHandler;
    private OrgFileDiscardHandler discardHandler;

    @BeforeEach
    void setUp() {
        tree = new OrgFileTreeSupport(
                projectMapper, projectTypeMapper, itemMapper, itemTaskNodeMapper,
                taskInstanceMapper, taskSubmissionMapper, userMapper, taskFormService, resourceDeprecationService);
        browseHandler = new OrgFileBrowseHandler(
                tree, projectTypeMapper, projectMapper, itemMapper, itemTaskNodeMapper,
                resourceService, resourceDeprecationService);
        downloadHandler = new OrgFileDownloadHandler(
                tree, taskInstanceMapper, itemMapper, resourceService, resourceDeprecationService);
        discardHandler = new OrgFileDiscardHandler(
                tree, taskInstanceMapper, resourceDeprecationService, clock);
        lenient().when(resourceDeprecationService.deprecatedIds(any())).thenReturn(Set.of());
    }

    @Test
    void treeSupportShouldHandleEdgeCasesAndFallbacks() {
        // typeName returns type.getName() when org matches
        Project p = Project.builder().id(10L).orgId(1L).typeId(2L).title("P").build();
        when(projectTypeMapper.selectById(2L))
                .thenReturn(ProjectType.builder().id(2L).orgId(1L).name("漫画").build());
        assertThat(tree.typeName(p)).isEqualTo("漫画");

        // requireItem missing
        when(itemMapper.selectById(999L)).thenReturn(null);
        assertThatThrownBy(() -> tree.requireItem(999L, 10L, 1L))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.DATA_NOT_EXIT.getCode());

        // nodesOf empty
        assertThat(tree.nodesOf(List.of())).isEmpty();

        // taskGroups skips node with null baseTaskId
        Item item = Item.builder().id(100L).projectId(10L).title("I").build();
        ItemTaskNode nullBase = ItemTaskNode.builder().id(1L).itemId(100L).baseTaskId(null).name("X").build();
        when(itemTaskNodeMapper.selectList(any())).thenReturn(List.of(nullBase));
        assertThat(tree.taskGroups(List.of(item))).isEmpty();

        // submitterNames empty userIds
        TaskSubmission noSubmitter = TaskSubmission.builder().id(1L).submitterId(null).build();
        assertThat(tree.submitterNames(List.of(noSubmitter))).isEmpty();

        // readFields blank & readValues blank
        assertThat(tree.readFields("  ")).isEmpty();
        assertThat(tree.readValues(List.of(), "  ")).isNull();

        // fileId catches invalid file id
        var fields = taskFormService.parseFields(FILE_SCHEMA);
        var values = new online.longlian.app.pojo.bo.common.TaskFormValuesResultBO(
                Map.of("script", Map.of("fileId", "not-a-number")), List.of());
        assertThat(tree.fileId(fields.get(0), values)).isNull();
    }

    @Test
    void treeSupportCurrentFileIdsAndRequireCurrentFieldEdgeCases() {
        TaskInstance inst = TaskInstance.builder().id(50L).itemTaskNodeId(60L).build();

        // node == null
        when(itemTaskNodeMapper.selectById(60L)).thenReturn(null);
        assertThat(tree.currentFileIds(inst)).isEmpty();
        assertThatThrownBy(() -> tree.requireCurrentField(inst, "script", 1L))
                .isInstanceOf(AppException.class);

        // invalid schema -> readFields returns null
        when(itemTaskNodeMapper.selectById(60L))
                .thenReturn(ItemTaskNode.builder().id(60L).metaSchema("{bad-json").build());
        assertThat(tree.currentFileIds(inst)).isEmpty();
        assertThatThrownBy(() -> tree.requireCurrentField(inst, "script", 1L))
                .isInstanceOf(AppException.class);

        // valid schema, blank metadata -> readValues returns null
        when(itemTaskNodeMapper.selectById(60L))
                .thenReturn(ItemTaskNode.builder().id(60L).metaSchema(FILE_SCHEMA).build());
        when(taskSubmissionMapper.selectList(any())).thenReturn(List.of(
                TaskSubmission.builder().id(1L).taskInstanceId(50L).status(TaskSubmissionStatus.SUBMITTED).metadata("").build()
        ));
        assertThat(tree.currentFileIds(inst)).isEmpty();
        assertThatThrownBy(() -> tree.requireCurrentField(inst, "script", 1L))
                .isInstanceOf(AppException.class);
    }

    @Test
    void treeSupportPendingFilesFiltersDeprecatedAndSkipsInvalidSubmission() {
        OrgFileTypeItemBO row = new OrgFileTypeItemBO(100L, "I1", 10L, "P1");
        ItemTaskNode node = ItemTaskNode.builder().id(60L).itemId(100L).baseTaskId(7L).name("翻译").metaSchema(FILE_SCHEMA).build();
        TaskInstance inst = TaskInstance.builder().id(50L).itemId(100L).projectId(10L).itemTaskNodeId(60L).build();
        TaskSubmission blankSub = TaskSubmission.builder().id(1L).taskInstanceId(50L).submitterId(4L).versionNo(1)
                .status(TaskSubmissionStatus.SUBMITTED).metadata("").build();
        TaskSubmission validSub = TaskSubmission.builder().id(2L).taskInstanceId(50L).submitterId(4L).versionNo(2)
                .status(TaskSubmissionStatus.SUBMITTED).metadata("{\"script\":{\"fileId\":\"777\"}}")
                .createdAt(LocalDateTime.of(2026, 11, 7, 10, 2, 0)).build();

        when(itemTaskNodeMapper.selectList(any())).thenReturn(List.of(node));
        when(taskInstanceMapper.selectList(any())).thenReturn(List.of(inst));
        when(taskSubmissionMapper.selectList(any())).thenReturn(List.of(blankSub, validSub));
        when(resourceDeprecationService.deprecatedIds(any())).thenReturn(Set.of(777L));

        List<OrgFileTreeSupport.PendingFile> result = tree.pendingFiles(List.of(row), 1L, 7L);
        assertThat(result).isEmpty();
    }

    @Test
    void browseHandlerEdgeCases() {
        // projectId == null && itemId != null
        assertThatThrownBy(() -> browseHandler.list(OrgFileListParamsBO.builder().orgId(1L).itemId(100L).build()))
                .isInstanceOf(AppException.class);

        // listItems when type mismatch
        Project p = Project.builder().id(10L).orgId(1L).typeId(2L).title("P").build();
        lenient().when(projectTypeMapper.selectById(9L))
                .thenReturn(ProjectType.builder().id(9L).orgId(1L).name("Other").build());
        lenient().when(projectTypeMapper.selectById(2L))
                .thenReturn(ProjectType.builder().id(2L).orgId(1L).name("漫画").build());
        when(projectMapper.selectById(10L)).thenReturn(p);
        assertThatThrownBy(() -> browseHandler.list(OrgFileListParamsBO.builder()
                .orgId(1L).typeId(9L).projectId(10L).pageNum(1).pageSize(10).build()))
                .isInstanceOf(AppException.class);

        // listFiles when type mismatch
        when(itemMapper.selectById(100L)).thenReturn(Item.builder().id(100L).projectId(10L).title("I").build());
        assertThatThrownBy(() -> browseHandler.list(OrgFileListParamsBO.builder()
                .orgId(1L).typeId(9L).projectId(10L).itemId(100L).pageNum(1).pageSize(10).build()))
                .isInstanceOf(AppException.class);

        // listTaskFiles with empty items and out-of-range page
        when(itemMapper.selectList(any())).thenReturn(List.of());
        when(itemTaskNodeMapper.selectList(any())).thenReturn(List.of());
        assertThatThrownBy(() -> browseHandler.list(OrgFileListParamsBO.builder()
                .orgId(1L).projectId(10L).view(OrgFileView.task).taskId(7L).pageNum(1).pageSize(10).build()))
                .isInstanceOf(AppException.class);

        // listFiles where submission has valid metadata but no fileIds -> fileIds.isEmpty()
        String optionalSchema = "[{\"key\":\"script\",\"label\":\"译稿\",\"type\":\"file\",\"required\":false,\"options\":[]}]";
        Item item = Item.builder().id(100L).projectId(10L).title("I").build();
        ItemTaskNode node = ItemTaskNode.builder().id(60L).itemId(100L).baseTaskId(7L).name("翻译").metaSchema(optionalSchema).build();
        TaskInstance inst = TaskInstance.builder().id(50L).itemId(100L).projectId(10L).itemTaskNodeId(60L).build();
        TaskSubmission emptyFileSub = TaskSubmission.builder().id(1L).taskInstanceId(50L).submitterId(4L).versionNo(1)
                .status(TaskSubmissionStatus.SUBMITTED).metadata("{}").build();
        when(itemMapper.selectById(100L)).thenReturn(item);
        when(itemTaskNodeMapper.selectList(any())).thenReturn(List.of(node));
        when(taskInstanceMapper.selectList(any())).thenReturn(List.of(inst));
        when(taskSubmissionMapper.selectList(any())).thenReturn(List.of(emptyFileSub));
        OrgFileEntriesResultBO fileRes = browseHandler.list(OrgFileListParamsBO.builder()
                .orgId(1L).projectId(10L).itemId(100L).pageNum(1).pageSize(10).build());
        assertThat(fileRes.getEntries()).isEmpty();

        // listTaskFiles with items non-empty and page out of range (chosen.isEmpty())
        when(itemMapper.selectList(any())).thenReturn(List.of(item));
        OrgFileEntriesResultBO taskPage = browseHandler.list(OrgFileListParamsBO.builder()
                .orgId(1L).projectId(10L).view(OrgFileView.task).taskId(7L).pageNum(5).pageSize(10).build());
        assertThat(taskPage.getEntries()).isEmpty();
    }

    @Test
    void downloadHandlerEdgeCasesAndAllTargetKinds() {
        // download: instance == null
        when(taskInstanceMapper.selectById(999L)).thenReturn(null);
        assertThatThrownBy(() -> downloadHandler.download(OrgFileDownloadParamsBO.builder()
                .orgId(1L).taskInstanceId(999L).fileId(777L).build()))
                .isInstanceOf(AppException.class);

        // download: activated resource missing
        Project p = Project.builder().id(10L).orgId(1L).typeId(2L).title("P").build();
        Item item = Item.builder().id(100L).projectId(10L).title("I").build();
        ItemTaskNode node = ItemTaskNode.builder().id(60L).itemId(100L).baseTaskId(7L).name("翻译").metaSchema(FILE_SCHEMA).build();
        TaskInstance inst = TaskInstance.builder().id(50L).itemId(100L).projectId(10L).itemTaskNodeId(60L).build();
        TaskSubmission sub = TaskSubmission.builder().id(1L).taskInstanceId(50L).submitterId(4L).versionNo(1)
                .status(TaskSubmissionStatus.SUBMITTED).metadata("{\"script\":{\"fileId\":\"777\"}}")
                .createdAt(LocalDateTime.of(2026, 11, 7, 10, 1, 0)).build();

        when(taskInstanceMapper.selectById(50L)).thenReturn(inst);
        when(itemMapper.selectById(100L)).thenReturn(item);
        when(projectMapper.selectById(10L)).thenReturn(p);
        when(itemTaskNodeMapper.selectById(60L)).thenReturn(node);
        when(taskSubmissionMapper.selectList(any())).thenReturn(List.of(sub));
        when(resourceService.findActivated(eq(OrgFileTreeSupport.TASK_SUBMIT), eq(50L), eq(1L), any()))
                .thenReturn(Map.of());
        assertThatThrownBy(() -> downloadHandler.download(OrgFileDownloadParamsBO.builder()
                .orgId(1L).taskInstanceId(50L).fileId(777L).build()))
                .isInstanceOf(AppException.class);

        // expand: null target
        assertThatThrownBy(() -> downloadHandler.expand(OrgFileExpansionParamsBO.builder()
                .orgId(1L).targets(List.of(OrgFileBatchTargetParamsBO.builder().kind(null).build())).build()))
                .isInstanceOf(AppException.class);

        // expand FILE: incomplete params
        assertThatThrownBy(() -> downloadHandler.expand(OrgFileExpansionParamsBO.builder()
                .orgId(1L).targets(List.of(OrgFileBatchTargetParamsBO.builder()
                        .kind(OrgFileBatchTargetKind.FILE).taskInstanceId(null).build())).build()))
                .isInstanceOf(AppException.class);

        // expand FILE: missing instance
        assertThatThrownBy(() -> downloadHandler.expand(OrgFileExpansionParamsBO.builder()
                .orgId(1L).targets(List.of(OrgFileBatchTargetParamsBO.builder()
                        .kind(OrgFileBatchTargetKind.FILE).taskInstanceId(999L).fileId(777L).fieldKey("script").build())).build()))
                .isInstanceOf(AppException.class);

        // expand FILE: deprecated file returns empty
        when(resourceDeprecationService.deprecatedIds(List.of(777L))).thenReturn(Set.of(777L));
        OrgFileExpansionResultBO depRes = downloadHandler.expand(OrgFileExpansionParamsBO.builder()
                .orgId(1L).targets(List.of(OrgFileBatchTargetParamsBO.builder()
                        .kind(OrgFileBatchTargetKind.FILE).taskInstanceId(50L).fileId(777L).fieldKey("script").build())).build());
        assertThat(depRes.getFiles()).isEmpty();
        when(resourceDeprecationService.deprecatedIds(any())).thenReturn(Set.of());

        // expand ITEM: null itemId & valid itemId
        assertThatThrownBy(() -> downloadHandler.expand(OrgFileExpansionParamsBO.builder()
                .orgId(1L).targets(List.of(OrgFileBatchTargetParamsBO.builder()
                        .kind(OrgFileBatchTargetKind.ITEM).itemId(null).build())).build()))
                .isInstanceOf(AppException.class);
        when(itemTaskNodeMapper.selectList(any())).thenReturn(List.of(node));
        when(taskInstanceMapper.selectList(any())).thenReturn(List.of(inst));
        when(projectTypeMapper.selectById(2L))
                .thenReturn(ProjectType.builder().id(2L).orgId(1L).name("漫画").build());
        when(resourceService.findActivated(eq(OrgFileTreeSupport.TASK_SUBMIT), eq(50L), eq(1L), any()))
                .thenReturn(Map.of(777L, new ActivatedResourceResultBO(
                        777L, "a.txt", 10L, "text/plain", StorageType.COS, "k", 1L)));
        OrgFileExpansionResultBO itemRes = downloadHandler.expand(OrgFileExpansionParamsBO.builder()
                .orgId(1L).targets(List.of(OrgFileBatchTargetParamsBO.builder()
                        .kind(OrgFileBatchTargetKind.ITEM).itemId(100L).build())).build());
        assertThat(itemRes.getFiles()).hasSize(1);

        // expand PROJECT: null projectId & project with empty items (downloadables empty)
        assertThatThrownBy(() -> downloadHandler.expand(OrgFileExpansionParamsBO.builder()
                .orgId(1L).targets(List.of(OrgFileBatchTargetParamsBO.builder()
                        .kind(OrgFileBatchTargetKind.PROJECT).projectId(null).build())).build()))
                .isInstanceOf(AppException.class);
        when(itemMapper.selectList(any())).thenReturn(List.of());
        OrgFileExpansionResultBO emptyProjRes = downloadHandler.expand(OrgFileExpansionParamsBO.builder()
                .orgId(1L).targets(List.of(OrgFileBatchTargetParamsBO.builder()
                        .kind(OrgFileBatchTargetKind.PROJECT).projectId(10L).build())).build());
        assertThat(emptyProjRes.getFiles()).isEmpty();

        // expand TASK: null projectId, null taskId, missing taskId
        assertThatThrownBy(() -> downloadHandler.expand(OrgFileExpansionParamsBO.builder()
                .orgId(1L).targets(List.of(OrgFileBatchTargetParamsBO.builder()
                        .kind(OrgFileBatchTargetKind.TASK).projectId(null).taskId(7L).build())).build()))
                .isInstanceOf(AppException.class);
        assertThatThrownBy(() -> downloadHandler.expand(OrgFileExpansionParamsBO.builder()
                .orgId(1L).targets(List.of(OrgFileBatchTargetParamsBO.builder()
                        .kind(OrgFileBatchTargetKind.TASK).projectId(10L).taskId(null).build())).build()))
                .isInstanceOf(AppException.class);
        assertThatThrownBy(() -> downloadHandler.expand(OrgFileExpansionParamsBO.builder()
                .orgId(1L).targets(List.of(OrgFileBatchTargetParamsBO.builder()
                        .kind(OrgFileBatchTargetKind.TASK).projectId(10L).taskId(999L).build())).build()))
                .isInstanceOf(AppException.class);

        // expand TYPE: null typeId, empty batch, and normal batch
        assertThatThrownBy(() -> downloadHandler.expand(OrgFileExpansionParamsBO.builder()
                .orgId(1L).targets(List.of(OrgFileBatchTargetParamsBO.builder()
                        .kind(OrgFileBatchTargetKind.TYPE).typeId(null).build())).build()))
                .isInstanceOf(AppException.class);
        when(itemMapper.selectByProjectType(eq(1L), eq(2L), eq(0L), anyInt()))
                .thenReturn(List.of());
        assertThat(downloadHandler.expand(OrgFileExpansionParamsBO.builder()
                .orgId(1L).targets(List.of(OrgFileBatchTargetParamsBO.builder()
                        .kind(OrgFileBatchTargetKind.TYPE).typeId(2L).build())).build()).getFiles()).isEmpty();

        List<OrgFileTypeItemBO> fullBatch = java.util.Collections.nCopies(100, new OrgFileTypeItemBO(100L, "I", 10L, "P"));
        when(itemMapper.selectByProjectType(eq(1L), eq(2L), eq(0L), anyInt()))
                .thenReturn(fullBatch);
        when(itemMapper.selectByProjectType(eq(1L), eq(2L), eq(100L), anyInt()))
                .thenReturn(List.of(new OrgFileTypeItemBO(100L, "I", 10L, "P")));
        OrgFileExpansionResultBO typeRes = downloadHandler.expand(OrgFileExpansionParamsBO.builder()
                .orgId(1L).targets(List.of(OrgFileBatchTargetParamsBO.builder()
                        .kind(OrgFileBatchTargetKind.TYPE).typeId(2L).build())).build());
        assertThat(typeRes.getFiles()).hasSize(1);
    }

    @Test
    void discardHandlerEdgeCases() {
        assertThatThrownBy(() -> discardHandler.discard(OrgFileDiscardParamsBO.builder()
                .orgId(1L).taskInstanceId(50L).fileId(777L).fieldKey("  ").build()))
                .isInstanceOf(AppException.class);

        when(taskInstanceMapper.selectById(999L)).thenReturn(null);
        assertThatThrownBy(() -> discardHandler.discard(OrgFileDiscardParamsBO.builder()
                .orgId(1L).taskInstanceId(999L).fileId(777L).fieldKey("script").build()))
                .isInstanceOf(AppException.class);
    }
}
