package online.longlian.app.service.orgadmin.file.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.ItemMapper;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.pojo.bo.project.ProjectAttachmentDownloadResultBO;
import online.longlian.app.pojo.bo.common.ActivatedResourceReadResultBO;
import online.longlian.app.pojo.bo.common.ActivatedResourceResultBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileBatchFileResultBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileBatchTargetParamsBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileDownloadParamsBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileExpansionParamsBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileExpansionResultBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileTypeItemBO;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.ProjectType;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.infra.storage.ResourceDeprecationService;
import online.longlian.app.infra.storage.ResourceService;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 组织文件下载与批量展开：按次签发下载链接，并将目录或文件多选展开为可下载文件清单。
 */
@Component
@RequiredArgsConstructor
class OrgFileDownloadHandler {

    private static final int TYPE_ITEM_BATCH = 100;

    private final OrgFileTreeSupport tree;
    private final TaskInstanceMapper taskInstanceMapper;
    private final ItemMapper itemMapper;
    private final ResourceService resourceService;
    private final ResourceDeprecationService resourceDeprecationService;

    private record Downloadable(
            Long taskInstanceId,
            String fieldKey,
            Long fileId,
            ActivatedResourceResultBO resource,
            String typeName,
            String projectTitle,
            String itemTitle,
            String taskName,
            String fieldLabel,
            Integer versionNo) {
    }

    ProjectAttachmentDownloadResultBO download(OrgFileDownloadParamsBO params) {
        TaskInstance instance = taskInstanceMapper.selectById(params.getTaskInstanceId());
        if (instance == null) {
            throw tree.missing("附件不存在");
        }
        tree.requireItem(instance.getItemId(), instance.getProjectId(), params.getOrgId());
        if (!tree.currentFileIds(instance).contains(params.getFileId())) {
            throw tree.missing("附件不存在");
        }
        ActivatedResourceResultBO resource = resourceService
                .findActivated(OrgFileTreeSupport.TASK_SUBMIT, instance.getId(), params.getOrgId(),
                        List.of(params.getFileId()))
                .get(params.getFileId());
        if (resource == null) {
            throw tree.missing("附件不存在");
        }
        ActivatedResourceReadResultBO read = resourceService.signDownload(resource);
        return ProjectAttachmentDownloadResultBO.builder()
                .readUrl(read.readUrl())
                .expireAt(read.expiresAt())
                .build();
    }

    OrgFileExpansionResultBO expand(OrgFileExpansionParamsBO params) {
        if (params.getTargets() == null || params.getTargets().isEmpty()) {
            throw new AppException(ResultCode.PARAM_ERROR, "请选择要展开的文件");
        }
        if (params.getTargets().size() > 100) {
            throw new AppException(ResultCode.PARAM_ERROR, "一次最多选择 100 项");
        }
        LinkedHashMap<String, Downloadable> ordered = new LinkedHashMap<>();
        for (OrgFileBatchTargetParamsBO target : params.getTargets()) {
            for (Downloadable file : resolveTarget(params.getOrgId(), target)) {
                ordered.putIfAbsent(downloadKey(file), file);
            }
        }
        List<OrgFileBatchFileResultBO> files = new ArrayList<>();
        for (Downloadable file : ordered.values()) {
            files.add(OrgFileBatchFileResultBO.builder()
                    .taskInstanceId(file.taskInstanceId())
                    .fieldKey(file.fieldKey())
                    .fileId(file.fileId())
                    .fileName(file.resource().fileName())
                    .fileSize(file.resource().fileSize())
                    .typeName(file.typeName())
                    .projectTitle(file.projectTitle())
                    .itemTitle(file.itemTitle())
                    .taskName(file.taskName())
                    .fieldLabel(file.fieldLabel())
                    .versionNo(file.versionNo())
                    .build());
        }
        return OrgFileExpansionResultBO.builder().files(files).build();
    }

    private List<Downloadable> resolveTarget(Long orgId, OrgFileBatchTargetParamsBO target) {
        if (target == null || target.getKind() == null) {
            throw new AppException(ResultCode.PARAM_ERROR, "展开目标不能为空");
        }
        return switch (target.getKind()) {
            case FILE -> resolveFile(orgId, target);
            case ITEM -> resolveItem(orgId, target.getItemId());
            case PROJECT -> resolveProject(orgId, target.getProjectId());
            case TYPE -> resolveType(orgId, target.getTypeId());
            case TASK -> resolveTask(orgId, target.getProjectId(), target.getTaskId());
        };
    }

    private List<Downloadable> resolveFile(Long orgId, OrgFileBatchTargetParamsBO target) {
        requireFileTarget(target);
        TaskInstance instance = taskInstanceMapper.selectById(target.getTaskInstanceId());
        if (instance == null) {
            throw tree.missing("附件不存在");
        }
        Item item = tree.requireItem(instance.getItemId(), instance.getProjectId(), orgId);
        Project project = tree.requireProject(item.getProjectId(), orgId);
        OrgFileTreeSupport.CurrentFile current = tree.requireCurrentField(
                instance, target.getFieldKey(), target.getFileId());
        if (resourceDeprecationService.deprecatedIds(List.of(target.getFileId())).contains(target.getFileId())) {
            return List.of();
        }
        ActivatedResourceResultBO resource = resourceService
                .findActivated(OrgFileTreeSupport.TASK_SUBMIT, instance.getId(), orgId, List.of(target.getFileId()))
                .get(target.getFileId());
        if (resource == null) {
            return List.of();
        }
        return List.of(new Downloadable(
                instance.getId(), current.field().key(), target.getFileId(), resource,
                tree.typeName(project), project.getTitle(), item.getTitle(), current.taskName(),
                current.field().label(), current.versionNo()));
    }

    private static void requireFileTarget(OrgFileBatchTargetParamsBO target) {
        if (target.getTaskInstanceId() == null || target.getFileId() == null
                || target.getFieldKey() == null || target.getFieldKey().isBlank()) {
            throw new AppException(ResultCode.PARAM_ERROR, "文件参数不完整");
        }
    }

    private List<Downloadable> resolveItem(Long orgId, Long itemId) {
        if (itemId == null) {
            throw new AppException(ResultCode.PARAM_ERROR, "项目不能为空");
        }
        Item item = tree.requireItem(itemId, null, orgId);
        Project project = tree.requireProject(item.getProjectId(), orgId);
        return downloadables(List.of(new OrgFileTypeItemBO(
                item.getId(), item.getTitle(), project.getId(), project.getTitle())), orgId, tree.typeName(project));
    }

    private List<Downloadable> resolveProject(Long orgId, Long projectId) {
        if (projectId == null) {
            throw new AppException(ResultCode.PARAM_ERROR, "企划不能为空");
        }
        Project project = tree.requireProject(projectId, orgId);
        List<Item> items = itemMapper.selectList(new LambdaQueryWrapper<Item>()
                .eq(Item::getProjectId, project.getId())
                .orderByAsc(Item::getSort)
                .orderByAsc(Item::getId));
        List<OrgFileTypeItemBO> rows = new ArrayList<>();
        for (Item item : items) {
            rows.add(new OrgFileTypeItemBO(item.getId(), item.getTitle(), project.getId(), project.getTitle()));
        }
        return downloadables(rows, orgId, tree.typeName(project));
    }

    private List<Downloadable> resolveTask(Long orgId, Long projectId, Long taskId) {
        if (projectId == null) {
            throw new AppException(ResultCode.PARAM_ERROR, "企划不能为空");
        }
        if (taskId == null) {
            throw new AppException(ResultCode.PARAM_ERROR, "任务不能为空");
        }
        Project project = tree.requireProject(projectId, orgId);
        List<Item> items = tree.itemsOf(project);
        if (tree.taskGroups(items).stream().noneMatch(group -> taskId.equals(group.baseTaskId()))) {
            throw tree.missing("任务不存在");
        }
        List<OrgFileTypeItemBO> rows = new ArrayList<>();
        for (Item item : items) {
            rows.add(new OrgFileTypeItemBO(item.getId(), item.getTitle(), project.getId(), project.getTitle()));
        }
        return downloadables(rows, orgId, tree.typeName(project), taskId);
    }

    private List<Downloadable> resolveType(Long orgId, Long typeId) {
        if (typeId == null) {
            throw new AppException(ResultCode.PARAM_ERROR, "企划类型不能为空");
        }
        ProjectType type = tree.requireType(typeId, orgId);
        List<Downloadable> files = new ArrayList<>();
        long offset = 0;
        while (true) {
            List<OrgFileTypeItemBO> items = itemMapper.selectByProjectType(
                    orgId, type.getId(), offset, TYPE_ITEM_BATCH);
            if (items == null || items.isEmpty()) {
                break;
            }
            files.addAll(downloadables(items, orgId, type.getName()));
            if (items.size() < TYPE_ITEM_BATCH) {
                break;
            }
            offset += items.size();
        }
        return files;
    }

    private List<Downloadable> downloadables(List<OrgFileTypeItemBO> items, Long orgId, String typeName) {
        return downloadables(items, orgId, typeName, null);
    }

    private List<Downloadable> downloadables(
            List<OrgFileTypeItemBO> items, Long orgId, String typeName, Long baseTaskId) {
        if (items.isEmpty()) {
            return List.of();
        }
        List<OrgFileTreeSupport.PendingFile> pending = tree.pendingFiles(items, orgId, baseTaskId);
        Map<Long, List<OrgFileTreeSupport.PendingFile>> byInstance = new LinkedHashMap<>();
        for (OrgFileTreeSupport.PendingFile file : pending) {
            byInstance.computeIfAbsent(file.instance().getId(), key -> new ArrayList<>()).add(file);
        }
        Map<Long, Map<Long, ActivatedResourceResultBO>> resourcesByInstance = new HashMap<>();
        for (Map.Entry<Long, List<OrgFileTreeSupport.PendingFile>> entry : byInstance.entrySet()) {
            List<Long> ids = entry.getValue().stream().map(OrgFileTreeSupport.PendingFile::fileId).distinct().toList();
            resourcesByInstance.put(entry.getKey(),
                    resourceService.findActivated(OrgFileTreeSupport.TASK_SUBMIT, entry.getKey(), orgId, ids));
        }
        List<Downloadable> files = new ArrayList<>();
        for (OrgFileTreeSupport.PendingFile file : pending) {
            ActivatedResourceResultBO resource = resourcesByInstance
                    .getOrDefault(file.instance().getId(), Map.of())
                    .get(file.fileId());
            if (resource == null) {
                continue;
            }
            files.add(new Downloadable(
                    file.instance().getId(), file.field().key(), file.fileId(), resource,
                    typeName, file.projectTitle(), file.itemTitle(), file.node().getName(),
                    file.field().label(), file.submission().getVersionNo()));
        }
        return files;
    }

    private static String downloadKey(Downloadable file) {
        return file.taskInstanceId() + "\u001f" + file.fieldKey() + "\u001f" + file.fileId();
    }
}
