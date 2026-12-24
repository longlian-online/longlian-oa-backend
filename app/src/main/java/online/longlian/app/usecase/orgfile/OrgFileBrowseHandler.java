package online.longlian.app.usecase.orgfile;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.enumeration.OrgFileSort;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.mapper.ItemMapper;
import online.longlian.app.mapper.ItemTaskNodeMapper;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.mapper.ProjectTypeMapper;
import online.longlian.app.pojo.bo.common.ActivatedResourceResultBO;
import online.longlian.app.pojo.bo.common.TaskFormFieldBO;
import online.longlian.app.pojo.bo.common.TaskFormValuesResultBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileEntriesResultBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileEntryResultBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileListParamsBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileTypeItemBO;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.ProjectType;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.pojo.entity.TaskSubmission;
import online.longlian.app.infra.storage.ResourceDeprecationService;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.common.enumeration.OrgFileEntryKind;
import online.longlian.common.enumeration.OrgFileView;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 组织文件目录浏览：支持类型 → 企划 → 项目视图 / 任务视图的分页列表。
 */
@Component
@RequiredArgsConstructor
class OrgFileBrowseHandler {

    private final OrgFileTreeSupport tree;
    private final ProjectTypeMapper projectTypeMapper;
    private final ProjectMapper projectMapper;
    private final ItemMapper itemMapper;
    private final ItemTaskNodeMapper itemTaskNodeMapper;
    private final ResourceService resourceService;
    private final ResourceDeprecationService resourceDeprecationService;

    OrgFileEntriesResultBO list(OrgFileListParamsBO params) {
        OrgFileView view = params.getView() == null ? OrgFileView.item : params.getView();
        if (params.getProjectId() == null) {
            if (params.getItemId() != null || params.getTaskId() != null) {
                throw tree.missing("企划不存在");
            }
            if (params.getTypeId() == null) {
                return listTypes(params);
            }
            return listProjects(params, tree.requireType(params.getTypeId(), params.getOrgId()));
        }
        Project project = tree.requireProject(params.getProjectId(), params.getOrgId());
        ProjectType type = tree.typeOf(project, params.getTypeId());
        if (view == OrgFileView.task) {
            if (params.getTaskId() != null) {
                return listTaskFiles(params, type, project);
            }
            return listTaskFolders(params, type, project);
        }
        if (params.getItemId() != null) {
            return listFiles(params, type);
        }
        return listItems(params, type);
    }

    private OrgFileEntriesResultBO listTaskFolders(
            OrgFileListParamsBO params, ProjectType type, Project project) {
        List<OrgFileTreeSupport.TaskGroup> groups = new ArrayList<>(tree.taskGroups(tree.itemsOf(project)));
        if (params.getSortBy() == OrgFileSort.NAME) {
            Comparator<String> nameOrder = String.CASE_INSENSITIVE_ORDER
                    .thenComparing(Comparator.naturalOrder());
            if (params.getOrderDir() == SortDirection.DESC) {
                nameOrder = nameOrder.reversed();
            }
            groups.sort(Comparator.comparing(OrgFileTreeSupport.TaskGroup::name, Comparator.nullsLast(nameOrder))
                    .thenComparing(OrgFileTreeSupport.TaskGroup::baseTaskId, Comparator.nullsLast(Long::compareTo)));
        } else if (params.getSortBy() == OrgFileSort.CREATED_AT) {
            boolean asc = params.getOrderDir() == SortDirection.ASC;
            Comparator<LocalDateTime> timeOrder = asc
                    ? Comparator.nullsLast(Comparator.naturalOrder())
                    : Comparator.nullsLast(Comparator.reverseOrder());
            Comparator<Long> idOrder = asc
                    ? Comparator.nullsLast(Comparator.naturalOrder())
                    : Comparator.nullsLast(Comparator.reverseOrder());
            groups.sort(Comparator.comparing(OrgFileTreeSupport.TaskGroup::createdAt, timeOrder)
                    .thenComparing(OrgFileTreeSupport.TaskGroup::baseTaskId, idOrder));
        }
        int from = (params.getPageNum() - 1) * params.getPageSize();
        int to = Math.min(from + params.getPageSize(), groups.size());
        List<OrgFileEntryResultBO> entries = new ArrayList<>();
        if (from < groups.size()) {
            for (OrgFileTreeSupport.TaskGroup group : groups.subList(from, to)) {
                entries.add(OrgFileEntryResultBO.builder()
                        .id(group.baseTaskId().toString())
                        .kind(OrgFileEntryKind.FOLDER)
                        .name(group.name())
                        .build());
            }
        }
        return folder(type, project, null, groups.size(), entries);
    }

    private OrgFileEntriesResultBO listTaskFiles(
            OrgFileListParamsBO params, ProjectType type, Project project) {
        List<Item> items = tree.itemsOf(project);
        OrgFileTreeSupport.TaskGroup group = tree.taskGroups(items).stream()
                .filter(candidate -> candidate.baseTaskId().equals(params.getTaskId()))
                .findFirst()
                .orElseThrow(() -> tree.missing("任务不存在"));
        List<OrgFileTypeItemBO> rows = new ArrayList<>();
        for (Item item : items) {
            rows.add(new OrgFileTypeItemBO(item.getId(), item.getTitle(), project.getId(), project.getTitle()));
        }
        List<OrgFileTreeSupport.PendingFile> pending = new ArrayList<>(
                tree.pendingFiles(rows, params.getOrgId(), params.getTaskId()));
        if (params.getSortBy() == OrgFileSort.RECENT_SUBMISSION) {
            pending.sort(submissionOrder(params.getOrderDir(), OrgFileTreeSupport.PendingFile::submission));
        }
        long pageStart = (long) (params.getPageNum() - 1) * params.getPageSize();
        long pageEnd = pageStart + params.getPageSize();
        List<OrgFileEntryResultBO> page = new ArrayList<>();
        appendPage(pending, 0, pageStart, pageEnd, page, params.getOrgId());
        OrgFileEntriesResultBO result = folder(type, project, null, pending.size(), page);
        result.setTaskId(group.baseTaskId());
        result.setTaskName(group.name());
        return result;
    }

    private OrgFileEntriesResultBO listTypes(OrgFileListParamsBO params) {
        Page<ProjectType> page = projectTypeMapper.selectOrgFilePage(
                new Page<>(params.getPageNum(), params.getPageSize()),
                params.getOrgId(), params.getSortBy(), params.getOrderDir());
        List<OrgFileEntryResultBO> entries = page.getRecords().stream()
                .map(type -> OrgFileEntryResultBO.builder()
                        .id(type.getId().toString())
                        .kind(OrgFileEntryKind.FOLDER)
                        .name(type.getName())
                        .build())
                .toList();
        return OrgFileEntriesResultBO.builder().total(page.getTotal()).entries(entries).build();
    }

    private OrgFileEntriesResultBO listProjects(OrgFileListParamsBO params, ProjectType type) {
        Page<Project> page = projectMapper.selectOrgFilePage(
                new Page<>(params.getPageNum(), params.getPageSize()),
                params.getOrgId(), type == null ? null : type.getId(), params.getSortBy(), params.getOrderDir());
        List<OrgFileEntryResultBO> entries = page.getRecords().stream()
                .map(project -> OrgFileEntryResultBO.builder()
                        .id(project.getId().toString())
                        .kind(OrgFileEntryKind.FOLDER)
                        .name(project.getTitle())
                        .build())
                .toList();
        return folder(type, null, null, page.getTotal(), entries);
    }

    private OrgFileEntriesResultBO listItems(OrgFileListParamsBO params, ProjectType type) {
        Project project = tree.requireProject(params.getProjectId(), params.getOrgId());
        Page<Item> page = itemMapper.selectOrgFilePage(
                new Page<>(params.getPageNum(), params.getPageSize()),
                project.getId(), params.getSortBy(), params.getOrderDir());
        List<OrgFileEntryResultBO> entries = page.getRecords().stream()
                .map(item -> OrgFileEntryResultBO.builder()
                        .id(item.getId().toString())
                        .kind(OrgFileEntryKind.FOLDER)
                        .name(item.getTitle())
                        .build())
                .toList();
        return folder(type, project, null, page.getTotal(), entries);
    }

    private OrgFileEntriesResultBO listFiles(OrgFileListParamsBO params, ProjectType type) {
        Item item = tree.requireItem(params.getItemId(), params.getProjectId(), params.getOrgId());
        Project project = tree.requireProject(item.getProjectId(), params.getOrgId());
        List<ItemFile> files = fileEntries(item.getId(), params.getOrgId());
        if (params.getSortBy() == OrgFileSort.RECENT_SUBMISSION) {
            files.sort(submissionOrder(params.getOrderDir(), ItemFile::submission));
        }
        List<OrgFileEntryResultBO> entries = files.stream().map(ItemFile::entry).toList();
        return folder(type, project, item, entries.size(), entries);
    }

    private static <T> Comparator<T> submissionOrder(
            SortDirection orderDir,
            Function<T, TaskSubmission> submission) {
        boolean asc = orderDir == SortDirection.ASC;
        Comparator<LocalDateTime> timeOrder = asc
                ? Comparator.nullsLast(Comparator.naturalOrder())
                : Comparator.nullsLast(Comparator.reverseOrder());
        Comparator<Long> idOrder = asc
                ? Comparator.nullsLast(Comparator.naturalOrder())
                : Comparator.nullsLast(Comparator.reverseOrder());
        // List.sort 稳定排序，同次提交内的多文件沿用 meta_schema 字段顺序。
        return Comparator.comparing((T item) -> submission.apply(item).getCreatedAt(), timeOrder)
                .thenComparing(item -> submission.apply(item).getId(), idOrder);
    }

    private record ItemFile(TaskSubmission submission, OrgFileEntryResultBO entry) {
    }

    private OrgFileEntriesResultBO folder(
            ProjectType type,
            Project project,
            Item item,
            long total,
            List<OrgFileEntryResultBO> entries) {
        return OrgFileEntriesResultBO.builder()
                .typeId(type == null ? null : type.getId())
                .typeName(type == null ? null : type.getName())
                .projectId(project == null ? null : project.getId())
                .projectTitle(project == null ? null : project.getTitle())
                .itemId(item == null ? null : item.getId())
                .itemTitle(item == null ? null : item.getTitle())
                .total(total)
                .entries(entries)
                .build();
    }

    private List<ItemFile> fileEntries(Long itemId, Long orgId) {
        List<ItemTaskNode> nodes = itemTaskNodeMapper.selectList(new LambdaQueryWrapper<ItemTaskNode>()
                .eq(ItemTaskNode::getItemId, itemId)
                .orderByAsc(ItemTaskNode::getSort)
                .orderByAsc(ItemTaskNode::getParallelSort)
                .orderByAsc(ItemTaskNode::getId));
        Map<Long, List<TaskInstance>> instancesByNode = tree.instancesByNode(itemId);
        List<TaskSubmission> submissions = tree.listedSubmissions(itemId);
        Map<Long, List<TaskSubmission>> versions = tree.versionsByInstance(submissions);
        Map<Long, String> nicknames = tree.submitterNames(submissions);
        List<ItemFile> entries = new ArrayList<>();
        for (ItemTaskNode node : nodes) {
            for (TaskInstance instance : instancesByNode.getOrDefault(node.getId(), List.of())) {
                for (TaskSubmission submission : versions.getOrDefault(instance.getId(), List.of())) {
                    entries.addAll(filesOf(node, instance, submission, orgId, nicknames));
                }
            }
        }
        return entries;
    }

    private List<ItemFile> filesOf(
            ItemTaskNode node,
            TaskInstance instance,
            TaskSubmission submission,
            Long orgId,
            Map<Long, String> nicknames) {
        List<TaskFormFieldBO> fields = tree.readFields(node.getMetaSchema());
        TaskFormValuesResultBO values = fields == null ? null : tree.readValues(fields, submission.getMetadata());
        if (fields == null || values == null) {
            return List.of();
        }
        List<Long> fileIds = new ArrayList<>();
        for (TaskFormFieldBO field : fields) {
            Long fileId = tree.fileId(field, values);
            if (fileId != null) {
                fileIds.add(fileId);
            }
        }
        Map<Long, ActivatedResourceResultBO> resources = fileIds.isEmpty()
                ? Map.of()
                : resourceService.findActivated(OrgFileTreeSupport.TASK_SUBMIT, instance.getId(), orgId, fileIds);
        Set<Long> deprecatedIds = resourceDeprecationService.deprecatedIds(fileIds);
        String submitterName = nicknames.getOrDefault(submission.getSubmitterId(), "");
        List<ItemFile> entries = new ArrayList<>();
        for (TaskFormFieldBO field : fields) {
            Long fileId = tree.fileId(field, values);
            if (fileId == null || deprecatedIds.contains(fileId)) {
                continue;
            }
            entries.add(new ItemFile(submission, tree.fileEntry(node, instance, submission, field, fileId,
                    resources.get(fileId), submitterName)));
        }
        return entries;
    }

    private void appendPage(
            List<OrgFileTreeSupport.PendingFile> pending,
            long batchStart,
            long pageStart,
            long pageEnd,
            List<OrgFileEntryResultBO> page,
            Long orgId) {
        List<OrgFileTreeSupport.PendingFile> chosen = new ArrayList<>();
        for (int index = 0; index < pending.size(); index++) {
            long position = batchStart + index;
            if (position >= pageStart && position < pageEnd) {
                chosen.add(pending.get(index));
            }
        }
        if (chosen.isEmpty()) {
            return;
        }
        Map<Long, List<OrgFileTreeSupport.PendingFile>> byInstance = new LinkedHashMap<>();
        for (OrgFileTreeSupport.PendingFile file : chosen) {
            byInstance.computeIfAbsent(file.instance().getId(), key -> new ArrayList<>()).add(file);
        }
        Map<Long, ActivatedResourceResultBO> resources = new HashMap<>();
        for (Map.Entry<Long, List<OrgFileTreeSupport.PendingFile>> entry : byInstance.entrySet()) {
            List<Long> ids = entry.getValue().stream().map(OrgFileTreeSupport.PendingFile::fileId).toList();
            resources.putAll(resourceService.findActivated(
                    OrgFileTreeSupport.TASK_SUBMIT, entry.getKey(), orgId, ids));
        }
        for (OrgFileTreeSupport.PendingFile file : chosen) {
            OrgFileEntryResultBO entry = tree.fileEntry(file.node(), file.instance(), file.submission(), file.field(),
                    file.fileId(), resources.get(file.fileId()), file.submitterName());
            entry.setSubtitle(file.subtitle());
            page.add(entry);
        }
    }
}
