package online.longlian.app.usecase.orgfile;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import online.longlian.app.common.enumeration.OrgFileSort;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.ItemMapper;
import online.longlian.app.mapper.ItemTaskNodeMapper;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.mapper.ProjectTypeMapper;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.mapper.TaskSubmissionMapper;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.bo.common.ActivatedResourceResultBO;
import online.longlian.app.pojo.bo.common.ActivatedResourceReadResultBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileDiscardParamsBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileExpansionParamsBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileExpansionResultBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileBatchTargetParamsBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileDownloadParamsBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileEntriesResultBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileListParamsBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileEntryResultBO;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.ProjectType;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.pojo.entity.TaskSubmission;
import online.longlian.app.pojo.entity.User;
import online.longlian.app.service.workflow.task.form.TaskFormService;
import online.longlian.app.infra.storage.ResourceDeprecationService;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.common.enumeration.OrgFileEntryKind;
import online.longlian.common.enumeration.OrgFileView;
import online.longlian.common.enumeration.OrgFileBatchTargetKind;
import online.longlian.common.enumeration.StorageType;
import online.longlian.common.enumeration.TaskSubmissionStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrgFileServiceTest {

    private static final String SCHEMA = """
            [{"key":"script","label":"译稿","type":"file","required":true,"options":[]},\
            {"key":"extra","label":"对照","type":"file","required":false,"options":[]},\
            {"key":"note","label":"备注","type":"text","required":false,"options":[]}]""";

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
    private OrgFileService service;

    @BeforeEach
    void noDeprecatedFiles() {
        OrgFileTreeSupport tree = new OrgFileTreeSupport(
                projectMapper, projectTypeMapper, itemMapper, itemTaskNodeMapper,
                taskInstanceMapper, taskSubmissionMapper, userMapper, taskFormService, resourceDeprecationService);
        OrgFileBrowseHandler browseHandler = new OrgFileBrowseHandler(
                tree, projectTypeMapper, projectMapper, itemMapper, itemTaskNodeMapper,
                resourceService, resourceDeprecationService);
        OrgFileDownloadHandler downloadHandler = new OrgFileDownloadHandler(
                tree, taskInstanceMapper, itemMapper, resourceService, resourceDeprecationService);
        OrgFileDiscardHandler discardHandler = new OrgFileDiscardHandler(
                tree, taskInstanceMapper, resourceDeprecationService, clock);
        service = new OrgFileService(browseHandler, downloadHandler, discardHandler);
        lenient().when(resourceDeprecationService.deprecatedIds(any())).thenReturn(java.util.Set.of());
    }

    @Test
    void shouldListPlanningsUnderAType() {
        when(projectTypeMapper.selectById(2L))
                .thenReturn(ProjectType.builder().id(2L).orgId(1L).name("漫画").build());
        when(projectMapper.selectOrgFileNameList(1L, 2L))
                .thenReturn(List.of(project(2L, "白企划"), project(1L, "阿企划")));

        OrgFileEntriesResultBO result = service.list(OrgFileListParamsBO.builder()
                .orgId(1L).typeId(2L).pageNum(1).pageSize(OrgFileService.PAGE_SIZE).build());

        assertThat(result.getTotal()).isEqualTo(2);
        assertThat(result.getTypeName()).isEqualTo("漫画");
        assertThat(result.getProjectId()).isNull();
        assertThat(result.getEntries()).extracting("name").containsExactly("阿企划", "白企划");
        assertThat(result.getEntries()).allMatch(entry -> entry.getKind() == OrgFileEntryKind.FOLDER);
    }

    @Test
    void shouldFailWhenProjectIsOutsideOrganization() {
        when(projectMapper.selectById(9L)).thenReturn(Project.builder().id(9L).orgId(2L).title("别人的企划").build());

        assertThatThrownBy(() -> service.list(OrgFileListParamsBO.builder().orgId(1L).projectId(9L).build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.DATA_NOT_EXIT.getCode());
    }

    @Test
    void shouldListEverySubmissionVersionNewestFirst() {
        when(itemMapper.selectById(3L)).thenReturn(Item.builder().id(3L).projectId(1L).title("第一话").build());
        when(projectMapper.selectById(1L)).thenReturn(project(1L, "阿企划"));
        when(itemTaskNodeMapper.selectList(any())).thenReturn(List.of(
                ItemTaskNode.builder().id(7L).itemId(3L).name("翻译").metaSchema(SCHEMA).sort(1).build()));
        when(taskInstanceMapper.selectList(any())).thenReturn(List.of(
                TaskInstance.builder().id(8L).itemId(3L).projectId(1L).itemTaskNodeId(7L).build()));
        when(taskSubmissionMapper.selectList(any())).thenReturn(List.of(
                submission(1L, 1, "{\"script\":{\"fileId\":\"100\"},\"note\":\"旧\"}"),
                submission(2L, 2, "{\"script\":{\"fileId\":\"101\"},\"extra\":{\"fileId\":\"202\"},\"note\":\"新\"}")));
        when(userMapper.selectList(any())).thenReturn(List.of(User.builder().id(4L).nickname("小林").build()));
        when(resourceService.findActivated(eq("task_submit"), eq(8L), eq(1L), eq(List.of(101L, 202L))))
                .thenReturn(Map.of(101L, resource(101L, "第一话译稿.pdf")));
        when(resourceService.findActivated(eq("task_submit"), eq(8L), eq(1L), eq(List.of(100L))))
                .thenReturn(Map.of());

        OrgFileEntriesResultBO result = service.list(OrgFileListParamsBO.builder()
                .orgId(1L).projectId(1L).itemId(3L).pageNum(1).pageSize(OrgFileService.PAGE_SIZE).build());

        assertThat(result.getProjectTitle()).isEqualTo("阿企划");
        assertThat(result.getItemTitle()).isEqualTo("第一话");
        assertThat(result.getEntries()).extracting(OrgFileEntryResultBO::getFileId)
                .containsExactly(101L, 202L, 100L);
        assertThat(result.getEntries()).extracting(OrgFileEntryResultBO::getVersionNo)
                .containsExactly(2, 2, 1);
        assertThat(result.getEntries().get(0).getName()).isEqualTo("第一话译稿.pdf");
        assertThat(result.getEntries().get(1).getName()).isEqualTo("对照");
        assertThat(result.getEntries().get(2).getName()).isEqualTo("译稿");
        assertThat(result.getEntries().get(2).getAvailability()).isEqualTo("unavailable");
    }

    @Test
    void shouldSkipTaskWhenStoredSubmissionIsCorrupt() {
        when(itemMapper.selectById(3L)).thenReturn(Item.builder().id(3L).projectId(1L).title("第一话").build());
        when(projectMapper.selectById(1L)).thenReturn(project(1L, "阿企划"));
        when(itemTaskNodeMapper.selectList(any())).thenReturn(List.of(
                ItemTaskNode.builder().id(7L).name("翻译").metaSchema("not-json").build()));
        when(taskInstanceMapper.selectList(any())).thenReturn(List.of(
                TaskInstance.builder().id(8L).itemTaskNodeId(7L).build()));
        when(taskSubmissionMapper.selectList(any())).thenReturn(List.of(
                submission(2L, 2, "{\"script\":{\"fileId\":\"101\"}}")));

        OrgFileEntriesResultBO result = service.list(OrgFileListParamsBO.builder()
                .orgId(1L).projectId(1L).itemId(3L).pageNum(1).pageSize(OrgFileService.PAGE_SIZE).build());

        assertThat(result.getEntries()).isEmpty();
    }

    @Test
    void shouldSignCurrentSubmissionFile() {
        TaskInstance instance = TaskInstance.builder().id(8L).itemId(3L).projectId(1L).itemTaskNodeId(7L).build();
        when(taskInstanceMapper.selectById(8L)).thenReturn(instance);
        when(itemMapper.selectById(3L)).thenReturn(Item.builder().id(3L).projectId(1L).title("第一话").build());
        when(projectMapper.selectById(1L)).thenReturn(project(1L, "阿企划"));
        when(itemTaskNodeMapper.selectById(7L)).thenReturn(
                ItemTaskNode.builder().id(7L).metaSchema(SCHEMA).build());
        when(taskSubmissionMapper.selectList(any())).thenReturn(List.of(
                submission(2L, 2, "{\"script\":{\"fileId\":\"101\"},\"note\":\"新\"}")));
        when(resourceService.findActivated("task_submit", 8L, 1L, List.of(101L)))
                .thenReturn(Map.of(101L, resource(101L, "第一话译稿.pdf")));
        when(resourceService.signDownload(any())).thenReturn(
                new ActivatedResourceReadResultBO(101L, "第一话译稿.pdf", 2048L, "application/pdf", "https://files/101", 50L));

        var result = service.download(OrgFileDownloadParamsBO.builder()
                .orgId(1L).taskInstanceId(8L).fileId(101L).build());

        assertThat(result.getReadUrl()).isEqualTo("https://files/101");
        assertThat(result.getExpireAt()).isEqualTo(50L);
    }

    @Test
    void shouldRemoveCurrentFileAndAskDeprecationToRespectOtherReferences() {
        when(taskInstanceMapper.selectById(8L)).thenReturn(
                TaskInstance.builder().id(8L).itemId(3L).projectId(1L).itemTaskNodeId(7L).build());
        when(itemMapper.selectById(3L)).thenReturn(Item.builder().id(3L).projectId(1L).build());
        when(projectMapper.selectById(1L)).thenReturn(project(1L, "阿企划"));
        when(itemTaskNodeMapper.selectById(7L)).thenReturn(
                ItemTaskNode.builder().id(7L).metaSchema(SCHEMA).build());
        when(taskSubmissionMapper.selectList(any())).thenReturn(List.of(
                submission(2L, 2, "{\"script\":{\"fileId\":\"101\"},\"note\":\"新\"}")));
        when(clock.instant()).thenReturn(Instant.parse("2026-11-07T02:00:00Z"));
        when(clock.getZone()).thenReturn(ZoneId.of("Asia/Shanghai"));
        when(resourceDeprecationService.deprecateTaskSubmitFile(
                eq(101L), eq(8L), eq(1L), eq(LocalDateTime.of(2026, 11, 7, 10, 0)))).thenReturn(true);

        service.discard(OrgFileDiscardParamsBO.builder()
                .orgId(1L).taskInstanceId(8L).fileId(101L).fieldKey("script").build());

        verify(taskSubmissionMapper, never()).update(any(), any());
        verify(resourceDeprecationService).deprecateTaskSubmitFile(
                eq(101L), eq(8L), eq(1L), eq(LocalDateTime.of(2026, 11, 7, 10, 0)));
    }

    @Test
    void shouldHideDeprecatedFilesFromTheFolder() {
        when(itemMapper.selectById(3L)).thenReturn(Item.builder().id(3L).projectId(1L).title("第一话").build());
        when(projectMapper.selectById(1L)).thenReturn(project(1L, "阿企划"));
        when(itemTaskNodeMapper.selectList(any())).thenReturn(List.of(
                ItemTaskNode.builder().id(7L).itemId(3L).name("翻译").metaSchema(SCHEMA).sort(1).build()));
        when(taskInstanceMapper.selectList(any())).thenReturn(List.of(
                TaskInstance.builder().id(8L).itemId(3L).projectId(1L).itemTaskNodeId(7L).build()));
        when(taskSubmissionMapper.selectList(any())).thenReturn(List.of(
                submission(2L, 2, "{\"script\":{\"fileId\":\"101\"},\"note\":\"新\"}")));
        when(resourceDeprecationService.deprecatedIds(List.of(101L))).thenReturn(java.util.Set.of(101L));

        OrgFileEntriesResultBO result = service.list(OrgFileListParamsBO.builder()
                .orgId(1L).projectId(1L).itemId(3L).pageNum(1).pageSize(OrgFileService.PAGE_SIZE).build());

        assertThat(result.getEntries()).isEmpty();
    }

    @Test
    void shouldFailDiscardWhenFieldDoesNotHoldThatFile() {
        when(taskInstanceMapper.selectById(8L)).thenReturn(
                TaskInstance.builder().id(8L).itemId(3L).projectId(1L).itemTaskNodeId(7L).build());
        when(itemMapper.selectById(3L)).thenReturn(Item.builder().id(3L).projectId(1L).build());
        when(projectMapper.selectById(1L)).thenReturn(project(1L, "阿企划"));
        when(itemTaskNodeMapper.selectById(7L)).thenReturn(
                ItemTaskNode.builder().id(7L).metaSchema(SCHEMA).build());
        when(taskSubmissionMapper.selectList(any())).thenReturn(List.of(
                submission(2L, 2, "{\"script\":{\"fileId\":\"101\"}}")));

        assertThatThrownBy(() -> service.discard(OrgFileDiscardParamsBO.builder()
                .orgId(1L).taskInstanceId(8L).fileId(101L).fieldKey("extra").build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.DATA_NOT_EXIT.getCode());
    }

    @Test
    void shouldFailDownloadWhenFileIsNotInCurrentSubmission() {
        when(taskInstanceMapper.selectById(8L)).thenReturn(
                TaskInstance.builder().id(8L).itemId(3L).projectId(1L).itemTaskNodeId(7L).build());
        when(itemMapper.selectById(3L)).thenReturn(Item.builder().id(3L).projectId(1L).build());
        when(projectMapper.selectById(1L)).thenReturn(project(1L, "阿企划"));
        when(itemTaskNodeMapper.selectById(7L)).thenReturn(
                ItemTaskNode.builder().id(7L).metaSchema(SCHEMA).build());
        when(taskSubmissionMapper.selectList(any())).thenReturn(List.of(
                submission(2L, 2, "{\"script\":{\"fileId\":\"101\"}}")));

        assertThatThrownBy(() -> service.download(OrgFileDownloadParamsBO.builder()
                .orgId(1L).taskInstanceId(8L).fileId(100L).build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.DATA_NOT_EXIT.getCode());
    }

    @Test
    void shouldReturnTheSecondPageOfFolders() {
        List<ProjectType> types = java.util.stream.IntStream.rangeClosed(1, 51)
                .mapToObj(i -> ProjectType.builder().id((long) i).orgId(1L)
                        .name(String.format("%03d", i)).priority(0).build())
                .toList();
        when(projectTypeMapper.selectOrgFileNameList(1L)).thenReturn(types);

        OrgFileEntriesResultBO result = service.list(OrgFileListParamsBO.builder()
                .orgId(1L).pageNum(2).pageSize(OrgFileService.PAGE_SIZE).build());

        assertThat(result.getTotal()).isEqualTo(51);
        assertThat(result.getEntries()).extracting("name").containsExactly("051");
    }

    @Test
    void shouldListTypesFromTheDatabasePage() {
        when(projectTypeMapper.selectOrgFileNameList(1L))
                .thenReturn(List.of(
                        ProjectType.builder().id(1L).orgId(1L).name("停用类型").priority(5).build(),
                        ProjectType.builder().id(2L).orgId(1L).name("漫画").priority(5).build(),
                        ProjectType.builder().id(3L).orgId(1L).name("小说").priority(1).build()));

        OrgFileEntriesResultBO result = service.list(OrgFileListParamsBO.builder()
                .orgId(1L).pageNum(1).pageSize(OrgFileService.PAGE_SIZE).build());

        assertThat(result.getTotal()).isEqualTo(3);
        assertThat(result.getTypeId()).isNull();
        assertThat(result.getEntries()).extracting("name").containsExactly("漫画", "停用类型", "小说");
        assertThat(result.getEntries()).allMatch(entry -> entry.getKind() == OrgFileEntryKind.FOLDER);
    }

    @Test
    void shouldRejectTypeOutsideOrganization() {
        when(projectTypeMapper.selectById(4L))
                .thenReturn(ProjectType.builder().id(4L).orgId(2L).name("外组织").build());

        assertThatThrownBy(() -> service.list(OrgFileListParamsBO.builder()
                .orgId(1L).typeId(4L).pageNum(1).pageSize(OrgFileService.PAGE_SIZE).build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.DATA_NOT_EXIT.getCode());
    }

    @Test
    void shouldRejectPlanningThatBelongsToAnotherType() {
        when(projectMapper.selectById(9L)).thenReturn(Project.builder().id(9L).orgId(1L).typeId(1L).title("小说企划").build());

        assertThatThrownBy(() -> service.list(OrgFileListParamsBO.builder()
                .orgId(1L).typeId(2L).projectId(9L).pageNum(1).pageSize(OrgFileService.PAGE_SIZE).build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.DATA_NOT_EXIT.getCode());
    }

    @Test
    void shouldUnionTasksFromProjectNodesWithoutReadingTaskTypes() {
        when(projectMapper.selectById(1L)).thenReturn(project(1L, "阿企划"));
        when(itemMapper.selectList(any())).thenReturn(List.of(
                Item.builder().id(3L).projectId(1L).title("第一话").sort(1L).build(),
                Item.builder().id(4L).projectId(1L).title("第二话").sort(2L).build()));
        when(itemTaskNodeMapper.selectList(any())).thenReturn(List.of(
                ItemTaskNode.builder().id(10L).itemId(4L).baseTaskId(11L).name("  ").sort(0).build(),
                ItemTaskNode.builder().id(8L).itemId(4L).baseTaskId(5L).name("旧翻译").sort(2).parallelSort(1).build(),
                ItemTaskNode.builder().id(7L).itemId(3L).baseTaskId(5L).name("翻译").sort(1).parallelSort(1).build(),
                ItemTaskNode.builder().id(9L).itemId(3L).baseTaskId(9L).name("校对").sort(3).build()));

        OrgFileEntriesResultBO result = service.list(OrgFileListParamsBO.builder()
                .orgId(1L).view(OrgFileView.task).projectId(1L)
                .pageNum(1).pageSize(OrgFileService.PAGE_SIZE).build());

        assertThat(result.getEntries()).extracting(OrgFileEntryResultBO::getName)
                .containsExactly("未命名", "翻译", "校对");
        assertThat(result.getEntries()).extracting(OrgFileEntryResultBO::getId)
                .containsExactly("11", "5", "9");
        assertThat(result.getEntries()).allMatch(entry -> entry.getKind() == OrgFileEntryKind.FOLDER);
    }

    @Test
    void shouldPageTaskFilesAcrossItemsUsingTheNodeName() {
        when(projectMapper.selectById(1L)).thenReturn(Project.builder().id(1L).orgId(1L).typeId(2L).title("阿企划").build());
        when(projectTypeMapper.selectById(2L)).thenReturn(ProjectType.builder().id(2L).orgId(1L).name("漫画").build());
        when(itemMapper.selectList(any())).thenReturn(List.of(
                Item.builder().id(3L).projectId(1L).title("第一话").sort(1L).build(),
                Item.builder().id(4L).projectId(1L).title("第二话").sort(2L).build()));
        when(itemTaskNodeMapper.selectList(any())).thenReturn(List.of(
                ItemTaskNode.builder().id(8L).itemId(4L).baseTaskId(5L).name("旧翻译").metaSchema(SCHEMA).sort(2).build(),
                ItemTaskNode.builder().id(7L).itemId(3L).baseTaskId(5L).name("翻译").metaSchema(SCHEMA).sort(1).build()));
        when(taskInstanceMapper.selectList(any())).thenReturn(List.of(
                TaskInstance.builder().id(8L).itemId(3L).projectId(1L).itemTaskNodeId(7L).build(),
                TaskInstance.builder().id(9L).itemId(4L).projectId(1L).itemTaskNodeId(8L).build()));
        when(taskSubmissionMapper.selectList(any())).thenReturn(List.of(
                submission(2L, 2, "{\"script\":{\"fileId\":\"101\"}}"),
                TaskSubmission.builder().id(3L).taskInstanceId(9L).submitterId(4L).versionNo(1)
                        .metadata("{\"script\":{\"fileId\":\"202\"}}").status(TaskSubmissionStatus.SUBMITTED)
                        .createdAt(LocalDateTime.of(2026, 11, 7, 11, 0)).build()));
        when(userMapper.selectList(any())).thenReturn(List.of(User.builder().id(4L).nickname("小林").build()));
        when(resourceService.findActivated(eq("task_submit"), eq(9L), eq(1L), eq(List.of(202L))))
                .thenReturn(Map.of(202L, resource(202L, "第二话译稿.pdf")));

        OrgFileEntriesResultBO result = service.list(OrgFileListParamsBO.builder()
                .orgId(1L).view(OrgFileView.task).projectId(1L).taskId(5L)
                .pageNum(2).pageSize(1).build());

        assertThat(result.getTaskName()).isEqualTo("翻译");
        assertThat(result.getTaskId()).isEqualTo(5L);
        assertThat(result.getTotal()).isEqualTo(2);
        assertThat(result.getEntries()).extracting("name").containsExactly("第二话译稿.pdf");
        assertThat(result.getEntries()).extracting("subtitle").containsExactly("第二话");
        verify(resourceService, never()).findActivated(eq("task_submit"), eq(8L), eq(1L), eq(List.of(101L)));
    }

    @Test
    void shouldRejectTaskThatNoProjectNodeUses() {
        when(projectMapper.selectById(1L)).thenReturn(project(1L, "阿企划"));
        when(itemMapper.selectList(any())).thenReturn(List.of(
                Item.builder().id(3L).projectId(1L).title("第一话").sort(1L).build()));
        when(itemTaskNodeMapper.selectList(any())).thenReturn(List.of(
                ItemTaskNode.builder().id(7L).itemId(3L).baseTaskId(5L).name("翻译").sort(1).build()));

        assertThatThrownBy(() -> service.list(OrgFileListParamsBO.builder()
                .orgId(1L).view(OrgFileView.task).projectId(1L).taskId(99L)
                .pageNum(1).pageSize(OrgFileService.PAGE_SIZE).build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.DATA_NOT_EXIT.getCode());
    }


    @Test
    void shouldListCurrentFileOnceWhenSelectedWithItsProject() {
        TaskInstance instance = TaskInstance.builder().id(8L).itemId(3L).projectId(1L).itemTaskNodeId(7L).build();
        when(projectMapper.selectById(1L)).thenReturn(project(1L, "阿企划"));
        when(itemMapper.selectList(any())).thenReturn(List.of(
                Item.builder().id(3L).projectId(1L).title("第一话").sort(1L).build(),
                Item.builder().id(4L).projectId(1L).title("第二话").sort(2L).build()));
        when(itemMapper.selectById(3L)).thenReturn(Item.builder().id(3L).projectId(1L).title("第一话").build());
        when(itemTaskNodeMapper.selectList(any())).thenReturn(List.of(
                ItemTaskNode.builder().id(7L).itemId(3L).name("翻译").metaSchema(SCHEMA).sort(1).build(),
                ItemTaskNode.builder().id(8L).itemId(4L).name("校对").metaSchema(SCHEMA).sort(1).build()));
        when(itemTaskNodeMapper.selectById(7L)).thenReturn(
                ItemTaskNode.builder().id(7L).itemId(3L).metaSchema(SCHEMA).build());
        when(taskInstanceMapper.selectList(any())).thenReturn(List.of(
                instance,
                TaskInstance.builder().id(9L).itemId(4L).projectId(1L).itemTaskNodeId(8L).build()));
        when(taskInstanceMapper.selectById(8L)).thenReturn(instance);
        when(taskSubmissionMapper.selectList(any())).thenReturn(List.of(
                submission(2L, 2, "{\"script\":{\"fileId\":\"101\"}}"),
                TaskSubmission.builder().id(3L).taskInstanceId(9L).submitterId(4L).versionNo(1)
                        .metadata("{\"script\":{\"fileId\":\"202\"}}").status(TaskSubmissionStatus.SUBMITTED)
                        .createdAt(LocalDateTime.of(2026, 11, 7, 11, 0)).build()));
        when(userMapper.selectList(any())).thenReturn(List.of());
        when(resourceService.findActivated(eq("task_submit"), eq(8L), eq(1L), eq(List.of(101L))))
                .thenReturn(Map.of(101L, resource(101L, "第一话译稿.pdf")));
        when(resourceService.findActivated(eq("task_submit"), eq(9L), eq(1L), eq(List.of(202L))))
                .thenReturn(Map.of());

        OrgFileExpansionResultBO result = service.expand(OrgFileExpansionParamsBO.builder()
                .orgId(1L)
                .targets(List.of(
                        OrgFileBatchTargetParamsBO.builder().kind(OrgFileBatchTargetKind.PROJECT).projectId(1L).build(),
                        OrgFileBatchTargetParamsBO.builder()
                                .kind(OrgFileBatchTargetKind.FILE)
                                .taskInstanceId(8L)
                                .fileId(101L)
                                .fieldKey("script")
                                .build()))
                .build());

        assertThat(result.getFiles()).hasSize(1);
        assertThat(result.getFiles().get(0).getFileName()).isEqualTo("第一话译稿.pdf");
        assertThat(result.getFiles().get(0).getProjectTitle()).isEqualTo("阿企划");
        assertThat(result.getFiles().get(0).getItemTitle()).isEqualTo("第一话");
        assertThat(result.getFiles().get(0).getTaskName()).isEqualTo("翻译");
        assertThat(result.getFiles().get(0).getFieldLabel()).isEqualTo("译稿");
        assertThat(result.getFiles().get(0).getTypeName()).isNull();
        assertThat(result.getFiles().get(0).getFieldKey()).isEqualTo("script");
        assertThat(result.getFiles().get(0).getFileId()).isEqualTo(101L);
        verify(resourceService, never()).signDownload(any());
    }

    @Test
    void shouldSkipUnavailableFileAndRejectOneOutsideTheCurrentSubmission() {
        TaskInstance instance = TaskInstance.builder().id(8L).itemId(3L).projectId(1L).itemTaskNodeId(7L).build();
        when(taskInstanceMapper.selectById(8L)).thenReturn(instance);
        when(itemMapper.selectById(3L)).thenReturn(Item.builder().id(3L).projectId(1L).build());
        when(projectMapper.selectById(1L)).thenReturn(project(1L, "阿企划"));
        when(itemTaskNodeMapper.selectById(7L)).thenReturn(
                ItemTaskNode.builder().id(7L).metaSchema(SCHEMA).build());
        when(taskSubmissionMapper.selectList(any())).thenReturn(List.of(
                submission(2L, 2, "{\"script\":{\"fileId\":\"101\"}}")));
        when(resourceService.findActivated(eq("task_submit"), eq(8L), eq(1L), eq(List.of(101L))))
                .thenReturn(Map.of());

        OrgFileExpansionResultBO skipped = service.expand(OrgFileExpansionParamsBO.builder()
                .orgId(1L)
                .targets(List.of(OrgFileBatchTargetParamsBO.builder()
                        .kind(OrgFileBatchTargetKind.FILE)
                        .taskInstanceId(8L)
                        .fileId(101L)
                        .fieldKey("script")
                        .build()))
                .build());

        assertThat(skipped.getFiles()).isEmpty();
        assertThatThrownBy(() -> service.expand(OrgFileExpansionParamsBO.builder()
                .orgId(1L)
                .targets(List.of(OrgFileBatchTargetParamsBO.builder()
                        .kind(OrgFileBatchTargetKind.FILE)
                        .taskInstanceId(8L)
                        .fileId(100L)
                        .fieldKey("script")
                        .build()))
                .build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.DATA_NOT_EXIT.getCode());
        verify(resourceService, never()).signDownload(any());
    }

    @Test
    void shouldRejectAnEmptyOrOversizedBatch() {
        assertThatThrownBy(() -> service.expand(OrgFileExpansionParamsBO.builder()
                .orgId(1L).targets(List.of()).build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());

        List<OrgFileBatchTargetParamsBO> targets = new java.util.ArrayList<>();
        for (int index = 0; index < 101; index++) {
            targets.add(OrgFileBatchTargetParamsBO.builder().kind(OrgFileBatchTargetKind.ITEM).itemId(1L).build());
        }
        assertThatThrownBy(() -> service.expand(OrgFileExpansionParamsBO.builder()
                .orgId(1L).targets(targets).build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());
    }

    @Test
    void shouldSortFoldersByChinesePinyinAndForwardCreatedAtPages() {
        when(projectTypeMapper.selectOrgFileNameList(1L)).thenReturn(List.of(
                ProjectType.builder().id(1L).orgId(1L).name("黑山羊").build(),
                ProjectType.builder().id(2L).orgId(1L).name("这份恋爱").build(),
                ProjectType.builder().id(3L).orgId(1L).name("傲娇").build()));
        Page<ProjectType> typeCreatedPage = new Page<>(1, OrgFileService.PAGE_SIZE);
        typeCreatedPage.setTotal(1);
        typeCreatedPage.setRecords(List.of(ProjectType.builder().id(2L).orgId(1L).name("漫画").build()));
        when(projectTypeMapper.selectOrgFileCreatedPage(any(), eq(1L), eq(SortDirection.DESC)))
                .thenReturn(typeCreatedPage);

        when(projectTypeMapper.selectById(2L))
                .thenReturn(ProjectType.builder().id(2L).orgId(1L).name("漫画").build());
        when(projectMapper.selectOrgFileNameList(1L, 2L)).thenReturn(List.of(
                project(10L, "黑山羊"), project(11L, "这份恋爱"), project(12L, "傲娇")));
        Page<Project> projectCreatedPage = new Page<>(1, OrgFileService.PAGE_SIZE);
        projectCreatedPage.setTotal(1);
        projectCreatedPage.setRecords(List.of(project(10L, "白企划")));
        when(projectMapper.selectOrgFileCreatedPage(any(), eq(1L), eq(2L), eq(SortDirection.DESC)))
                .thenReturn(projectCreatedPage);

        when(projectMapper.selectById(10L)).thenReturn(project(10L, "白企划"));
        when(itemMapper.selectOrgFileNameList(10L)).thenReturn(List.of(
                Item.builder().id(30L).projectId(10L).title("第10话").build(),
                Item.builder().id(31L).projectId(10L).title("第2话").build()));
        Page<Item> itemCreatedPage = new Page<>(1, OrgFileService.PAGE_SIZE);
        itemCreatedPage.setTotal(1);
        itemCreatedPage.setRecords(List.of(Item.builder().id(30L).projectId(10L).title("第二话").build()));
        when(itemMapper.selectOrgFilePage(any(), eq(10L), eq(OrgFileSort.CREATED_AT), eq(SortDirection.DESC)))
                .thenReturn(itemCreatedPage);

        assertThat(service.list(OrgFileListParamsBO.builder()
                .orgId(1L).sortBy(OrgFileSort.NAME).orderDir(SortDirection.DESC)
                .pageNum(1).pageSize(OrgFileService.PAGE_SIZE).build()).getEntries())
                .extracting(OrgFileEntryResultBO::getName).containsExactly("这份恋爱", "黑山羊", "傲娇");
        assertThat(service.list(OrgFileListParamsBO.builder()
                .orgId(1L).sortBy(OrgFileSort.CREATED_AT).orderDir(SortDirection.DESC)
                .pageNum(1).pageSize(OrgFileService.PAGE_SIZE).build()).getEntries())
                .extracting(OrgFileEntryResultBO::getName).containsExactly("漫画");
        assertThat(service.list(OrgFileListParamsBO.builder()
                .orgId(1L).typeId(2L).sortBy(OrgFileSort.NAME).orderDir(SortDirection.ASC)
                .pageNum(1).pageSize(OrgFileService.PAGE_SIZE).build()).getEntries())
                .extracting(OrgFileEntryResultBO::getName).containsExactly("傲娇", "黑山羊", "这份恋爱");
        assertThat(service.list(OrgFileListParamsBO.builder()
                .orgId(1L).typeId(2L).sortBy(OrgFileSort.NAME).orderDir(SortDirection.DESC)
                .pageNum(1).pageSize(OrgFileService.PAGE_SIZE).build()).getEntries())
                .extracting(OrgFileEntryResultBO::getName).containsExactly("这份恋爱", "黑山羊", "傲娇");
        assertThat(service.list(OrgFileListParamsBO.builder()
                .orgId(1L).typeId(2L).sortBy(OrgFileSort.CREATED_AT).orderDir(SortDirection.DESC)
                .pageNum(1).pageSize(OrgFileService.PAGE_SIZE).build()).getEntries())
                .extracting(OrgFileEntryResultBO::getName).containsExactly("白企划");
        assertThat(service.list(OrgFileListParamsBO.builder()
                .orgId(1L).projectId(10L).sortBy(OrgFileSort.NAME).orderDir(SortDirection.ASC)
                .pageNum(1).pageSize(OrgFileService.PAGE_SIZE).build()).getEntries())
                .extracting(OrgFileEntryResultBO::getName).containsExactly("第2话", "第10话");
        assertThat(service.list(OrgFileListParamsBO.builder()
                .orgId(1L).projectId(10L).sortBy(OrgFileSort.CREATED_AT).orderDir(SortDirection.DESC)
                .pageNum(1).pageSize(OrgFileService.PAGE_SIZE).build()).getEntries())
                .extracting(OrgFileEntryResultBO::getName).containsExactly("第二话");
    }

    @Test
    void shouldSortTaskFoldersByNameAndCreatedAtAscendingAndDescending() {
        when(projectMapper.selectById(1L)).thenReturn(project(1L, "阿企划"));
        when(itemMapper.selectList(any())).thenReturn(List.of(
                Item.builder().id(3L).projectId(1L).title("第一话").build(),
                Item.builder().id(4L).projectId(1L).title("第二话").build()));
        when(itemTaskNodeMapper.selectList(any())).thenReturn(List.of(
                ItemTaskNode.builder().id(7L).itemId(3L).baseTaskId(101L).name("嵌字").sort(1)
                        .createdAt(LocalDateTime.of(2026, 2, 1, 10, 0, 0)).build(),
                ItemTaskNode.builder().id(11L).itemId(4L).baseTaskId(101L).name("嵌字").sort(1)
                        .createdAt(null).build(),
                ItemTaskNode.builder().id(12L).itemId(4L).baseTaskId(101L).name("嵌字").sort(1)
                        .createdAt(LocalDateTime.of(2026, 2, 15, 10, 0, 0)).build(),
                ItemTaskNode.builder().id(8L).itemId(3L).baseTaskId(102L).name("翻译").sort(2)
                        .createdAt(LocalDateTime.of(2026, 3, 1, 10, 0, 0)).build(),
                ItemTaskNode.builder().id(9L).itemId(3L).baseTaskId(103L).name("修图").sort(3)
                        .createdAt(null).build(),
                ItemTaskNode.builder().id(10L).itemId(4L).baseTaskId(102L).name("翻译").sort(2)
                        .createdAt(LocalDateTime.of(2026, 1, 1, 10, 0, 0)).build()));

        OrgFileEntriesResultBO asc = service.list(OrgFileListParamsBO.builder()
                .orgId(1L).projectId(1L).view(OrgFileView.task)
                .sortBy(OrgFileSort.NAME).orderDir(SortDirection.ASC)
                .pageNum(1).pageSize(OrgFileService.PAGE_SIZE).build());
        OrgFileEntriesResultBO desc = service.list(OrgFileListParamsBO.builder()
                .orgId(1L).projectId(1L).view(OrgFileView.task)
                .sortBy(OrgFileSort.NAME).orderDir(SortDirection.DESC)
                .pageNum(1).pageSize(OrgFileService.PAGE_SIZE).build());
        OrgFileEntriesResultBO newestCreated = service.list(OrgFileListParamsBO.builder()
                .orgId(1L).projectId(1L).view(OrgFileView.task)
                .sortBy(OrgFileSort.CREATED_AT).orderDir(SortDirection.DESC)
                .pageNum(1).pageSize(OrgFileService.PAGE_SIZE).build());
        OrgFileEntriesResultBO oldestCreated = service.list(OrgFileListParamsBO.builder()
                .orgId(1L).projectId(1L).view(OrgFileView.task)
                .sortBy(OrgFileSort.CREATED_AT).orderDir(SortDirection.ASC)
                .pageNum(1).pageSize(OrgFileService.PAGE_SIZE).build());

        assertThat(asc.getEntries()).extracting(OrgFileEntryResultBO::getId)
                .containsExactly("102", "101", "103");
        assertThat(desc.getEntries()).extracting(OrgFileEntryResultBO::getId)
                .containsExactly("103", "101", "102");
        assertThat(newestCreated.getEntries()).extracting(OrgFileEntryResultBO::getId)
                .containsExactly("101", "102", "103");
        assertThat(oldestCreated.getEntries()).extracting(OrgFileEntryResultBO::getId)
                .containsExactly("102", "101", "103");
    }

    @Test
    void shouldSortFilesAndTaskFilesBySubmissionTimeDeterministicallyWithinSameSecond() {
        LocalDateTime sameSecond = LocalDateTime.of(2026, 11, 7, 10, 0, 0);
        when(itemMapper.selectById(3L)).thenReturn(Item.builder().id(3L).projectId(1L).title("第一话").build());
        when(projectMapper.selectById(1L)).thenReturn(project(1L, "阿企划"));
        when(itemMapper.selectList(any())).thenReturn(List.of(Item.builder().id(3L).projectId(1L).title("第一话").build()));
        when(itemTaskNodeMapper.selectList(any())).thenReturn(List.of(
                ItemTaskNode.builder().id(7L).itemId(3L).baseTaskId(101L).name("翻译").metaSchema(SCHEMA).sort(1).build(),
                ItemTaskNode.builder().id(8L).itemId(3L).baseTaskId(102L).name("校对").metaSchema(SCHEMA).sort(2).build()));
        when(taskInstanceMapper.selectList(any())).thenReturn(List.of(
                TaskInstance.builder().id(8L).itemId(3L).projectId(1L).itemTaskNodeId(7L).build(),
                TaskInstance.builder().id(9L).itemId(3L).projectId(1L).itemTaskNodeId(8L).build()));
        TaskSubmission v1 = TaskSubmission.builder()
                .id(1L).taskInstanceId(8L).submitterId(4L).versionNo(1)
                .metadata("{\"script\":{\"fileId\":\"100\"}}")
                .status(TaskSubmissionStatus.SUBMITTED).createdAt(sameSecond).build();
        TaskSubmission v2 = TaskSubmission.builder()
                .id(2L).taskInstanceId(8L).submitterId(4L).versionNo(2)
                .metadata("{\"script\":{\"fileId\":\"101\"},\"extra\":{\"fileId\":\"102\"}}")
                .status(TaskSubmissionStatus.SUBMITTED).createdAt(sameSecond).build();
        TaskSubmission crossTaskLater = TaskSubmission.builder()
                .id(3L).taskInstanceId(9L).submitterId(4L).versionNo(1)
                .metadata("{\"script\":{\"fileId\":\"103\"}}")
                .status(TaskSubmissionStatus.SUBMITTED).createdAt(sameSecond).build();
        when(taskSubmissionMapper.selectList(any())).thenReturn(List.of(v1, v2, crossTaskLater));
        when(userMapper.selectList(any())).thenReturn(List.of(User.builder().id(4L).nickname("小林").build()));
        when(resourceService.findActivated(eq("task_submit"), eq(8L), eq(1L), any()))
                .thenAnswer(inv -> {
                    List<Long> ids = inv.getArgument(3);
                    Map<Long, ActivatedResourceResultBO> map = new java.util.HashMap<>();
                    if (ids.contains(100L)) map.put(100L, resource(100L, "v1.pdf"));
                    if (ids.contains(101L)) map.put(101L, resource(101L, "v2-script.pdf"));
                    if (ids.contains(102L)) map.put(102L, resource(102L, "v2-extra.pdf"));
                    return map;
                });
        when(resourceService.findActivated(eq("task_submit"), eq(9L), eq(1L), any()))
                .thenReturn(Map.of(103L, resource(103L, "proofread-v1.pdf")));

        OrgFileEntriesResultBO oldestFirst = service.list(OrgFileListParamsBO.builder()
                .orgId(1L).projectId(1L).itemId(3L)
                .sortBy(OrgFileSort.RECENT_SUBMISSION).orderDir(SortDirection.ASC)
                .pageNum(1).pageSize(OrgFileService.PAGE_SIZE).build());
        assertThat(oldestFirst.getEntries()).extracting(OrgFileEntryResultBO::getName)
                .containsExactly("v1.pdf", "v2-script.pdf", "v2-extra.pdf", "proofread-v1.pdf");

        OrgFileEntriesResultBO newestFirst = service.list(OrgFileListParamsBO.builder()
                .orgId(1L).projectId(1L).itemId(3L)
                .sortBy(OrgFileSort.RECENT_SUBMISSION).orderDir(SortDirection.DESC)
                .pageNum(1).pageSize(OrgFileService.PAGE_SIZE).build());
        assertThat(newestFirst.getEntries()).extracting(OrgFileEntryResultBO::getName)
                .containsExactly("proofread-v1.pdf", "v2-script.pdf", "v2-extra.pdf", "v1.pdf");

        OrgFileEntriesResultBO taskNewest = service.list(OrgFileListParamsBO.builder()
                .orgId(1L).projectId(1L).view(OrgFileView.task).taskId(101L)
                .sortBy(OrgFileSort.RECENT_SUBMISSION).orderDir(SortDirection.DESC)
                .pageNum(1).pageSize(OrgFileService.PAGE_SIZE).build());
        assertThat(taskNewest.getEntries()).extracting(OrgFileEntryResultBO::getName)
                .containsExactly("v2-script.pdf", "v2-extra.pdf", "v1.pdf");

        OrgFileEntriesResultBO taskPage1 = service.list(OrgFileListParamsBO.builder()
                .orgId(1L).projectId(1L).view(OrgFileView.task).taskId(101L)
                .sortBy(OrgFileSort.RECENT_SUBMISSION).orderDir(SortDirection.ASC)
                .pageNum(1).pageSize(2).build());
        OrgFileEntriesResultBO taskPage2 = service.list(OrgFileListParamsBO.builder()
                .orgId(1L).projectId(1L).view(OrgFileView.task).taskId(101L)
                .sortBy(OrgFileSort.RECENT_SUBMISSION).orderDir(SortDirection.ASC)
                .pageNum(2).pageSize(2).build());
        assertThat(taskPage1.getEntries()).extracting(OrgFileEntryResultBO::getName)
                .containsExactly("v1.pdf", "v2-script.pdf");
        assertThat(taskPage2.getEntries()).extracting(OrgFileEntryResultBO::getName)
                .containsExactly("v2-extra.pdf");
    }

    private Project project(Long id, String title) {
        return Project.builder().id(id).orgId(1L).title(title).build();
    }

    private TaskSubmission submission(Long id, int version, String metadata) {
        return TaskSubmission.builder()
                .id(id)
                .taskInstanceId(8L)
                .submitterId(4L)
                .versionNo(version)
                .metadata(metadata)
                .status(TaskSubmissionStatus.SUBMITTED)
                .createdAt(LocalDateTime.of(2026, 11, 7, 10, version, 0))
                .build();
    }

    private ActivatedResourceResultBO resource(Long id, String name) {
        return new ActivatedResourceResultBO(id, name, 2048L, "application/pdf", StorageType.COS, "task_submit/" + id + ".pdf", 1L);
    }
}
