package online.longlian.app.service.workflow.item;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.util.PageResults;
import online.longlian.app.infra.event.DomainEvent;
import online.longlian.app.infra.event.DomainEventBus;
import online.longlian.app.infra.event.DomainEventPayloads;
import online.longlian.app.infra.webhook.WebhookEventCatalog;
import online.longlian.app.pojo.bo.common.DeletionTargetRenamedEvent;
import online.longlian.app.pojo.bo.common.UserSummaryBO;
import online.longlian.app.service.user.UserSummaryResolver;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.mapper.ItemMapper;
import online.longlian.app.mapper.ItemTaskFlowMapper;
import online.longlian.app.mapper.ItemTaskNodeMapper;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.mapper.TaskTemplateMapper;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.workflow.item.ItemCreateParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemCreateResultBO;
import online.longlian.app.pojo.bo.workflow.item.ItemCreatedNodeResultBO;
import online.longlian.app.pojo.bo.workflow.item.ItemDeleteParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemKeysetListParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemKeysetListResultBO;
import online.longlian.app.pojo.bo.workflow.item.ItemListParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemOrderEntryResultBO;
import online.longlian.app.pojo.bo.workflow.item.ItemOrderQueryParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemReorderParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemSortUpdateBO;
import online.longlian.app.pojo.bo.workflow.item.ItemStageSortResultBO;
import online.longlian.app.pojo.bo.workflow.item.ItemUpdateParamsBO;
import online.longlian.app.pojo.bo.project.ProjectAccessParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemCompleteParamsBO;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.ItemTaskFlow;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.pojo.entity.TaskTemplate;
import online.longlian.app.pojo.bo.workflow.item.ProjectItemListResultBO;
import online.longlian.app.service.workflow.flow.ItemTaskFlowInitializer;
import online.longlian.app.service.project.ProjectService;
import online.longlian.common.enumeration.DeletionTargetType;
import online.longlian.common.enumeration.ItemStatus;
import online.longlian.common.enumeration.Status;
import online.longlian.common.enumeration.TaskInstanceStatus;
import online.longlian.app.mapper.TaskSubmissionMapper;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ItemService {

    private final ProjectMapper projectMapper;
    private final ItemMapper itemMapper;
    private final ItemTaskFlowMapper itemTaskFlowMapper;
    private final ItemTaskNodeMapper itemTaskNodeMapper;
    private final TaskTemplateMapper taskTemplateMapper;
    private final TaskInstanceMapper taskInstanceMapper;
    private final TaskSubmissionMapper taskSubmissionMapper;
    private final Clock clock;
    private final ItemQueryBuilder itemQueryBuilder;
    private final ItemAssembler itemAssembler;
    private final ProjectService projectService;
    private final ItemTaskFlowInitializer itemTaskFlowInitializer;
    private final DomainEventBus domainEventBus;
    private final UserSummaryResolver userSummaryResolver;
    private final ApplicationEventPublisher eventPublisher;

    public PageResultBO<ProjectItemListResultBO> listProjectItems(ItemListParamsBO params) {
        Project project = projectMapper.selectById(params.getProjectId());
        if (project == null || !project.getOrgId().equals(params.getOrgId())
                || project.getResourceStatus() != Status.ENABLED) {
            throw new AppException(ResultCode.DATA_NOT_EXIT);
        }

        Page<Item> page = new Page<>(params.getPage().getPageNum(), params.getPage().getPageSize());
        Page<Item> itemPage = itemMapper.selectPage(page, itemQueryBuilder.buildListQuery(params));
        return PageResults.fromBatch(itemPage, items -> {
            List<ProjectItemListResultBO> list = itemAssembler.assembleList(items);
            markSubmissionRecords(list);
            return list;
        });
    }

    public ItemKeysetListResultBO listProjectItemsKeyset(ItemKeysetListParamsBO params) {
        Project project = projectMapper.selectById(params.projectId());
        if (project == null || !project.getOrgId().equals(params.orgId())
                || project.getResourceStatus() != Status.ENABLED) {
            throw new AppException(ResultCode.DATA_NOT_EXIT);
        }

        LambdaQueryWrapper<Item> wrapper = new LambdaQueryWrapper<Item>()
                .eq(Item::getProjectId, params.projectId())
                .orderByAsc(Item::getUpdatedAt)
                .orderByAsc(Item::getId)
                .last("LIMIT " + (params.limit() + 1));
        if (params.keyword() != null && !params.keyword().isBlank()) {
            wrapper.like(Item::getTitle, params.keyword().trim());
        }
        if (params.status() != null) {
            wrapper.eq(Item::getStatus, params.status());
        }
        if (params.updatedSince() != null) {
            wrapper.ge(Item::getUpdatedAt, params.updatedSince());
        }
        if (params.afterUpdatedAt() != null) {
            wrapper.and(w -> w.gt(Item::getUpdatedAt, params.afterUpdatedAt())
                    .or(inner -> inner.eq(Item::getUpdatedAt, params.afterUpdatedAt())
                            .gt(Item::getId, params.afterId())));
        }
        List<Item> items = itemMapper.selectList(wrapper);
        boolean hasMore = items.size() > params.limit();
        if (hasMore) {
            items = items.subList(0, params.limit());
        }
        if (items.isEmpty()) {
            return new ItemKeysetListResultBO(Collections.emptyList(), null, null, false);
        }
        List<ProjectItemListResultBO> list = itemAssembler.assembleList(items);
        markSubmissionRecords(list);
        Item last = items.get(items.size() - 1);
        return new ItemKeysetListResultBO(list, last.getId(), last.getUpdatedAt(), hasMore);
    }

    public List<ItemStageSortResultBO> listItemStageSorts(List<Long> itemIds) {
        if (itemIds == null || itemIds.isEmpty()) {
            return List.of();
        }
        return itemTaskNodeMapper.selectList(new LambdaQueryWrapper<ItemTaskNode>()
                        .select(ItemTaskNode::getItemId, ItemTaskNode::getSort)
                        .in(ItemTaskNode::getItemId, itemIds)
                        .orderByAsc(ItemTaskNode::getItemId, ItemTaskNode::getSort)).stream()
                .map(node -> new ItemStageSortResultBO(node.getItemId(), node.getSort()))
                .toList();
    }

    public List<ItemOrderEntryResultBO> getProjectItemOrder(ItemOrderQueryParamsBO params) {
        checkProjectCreator(params.getProjectId(), params.getOperatorId(), params.getOrgId(),
                params.isAllowAdminOverride());
        return itemMapper.selectList(new LambdaQueryWrapper<Item>()
                        .select(Item::getId, Item::getTitle)
                        .eq(Item::getProjectId, params.getProjectId())
                        .orderByAsc(Item::getSort, Item::getId)).stream()
                .map(item -> new ItemOrderEntryResultBO(item.getId(), item.getTitle()))
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public void reorderProjectItems(ItemReorderParamsBO params) {
        lockProjectCreator(params.getProjectId(), params.getOperatorId(), params.getOrgId(),
                params.isAllowAdminOverride());
        List<Long> expected = params.getExpectedItemIds();
        List<Long> requested = params.getItemIds();
        Set<Long> expectedSet = new HashSet<>(expected);
        Set<Long> requestedSet = new HashSet<>(requested);
        if (expectedSet.size() != expected.size() || requestedSet.size() != requested.size()
                || !expectedSet.equals(requestedSet)) {
            throw new AppException(ResultCode.PARAM_ERROR, "排序前后必须包含相同且不重复的项目");
        }

        // 锁定当前读，避免复用外层事务较早建立的 MVCC 快照。
        List<Item> items = itemMapper.selectList(new LambdaQueryWrapper<Item>()
                .select(Item::getId, Item::getSort)
                .eq(Item::getProjectId, params.getProjectId())
                .orderByAsc(Item::getId)
                .last("FOR UPDATE"));
        if (items.size() != expectedSet.size()
                || items.stream().anyMatch(item -> !expectedSet.contains(item.getId()))) {
            throw orderConflict();
        }
        List<Long> current = items.stream()
                .sorted(Comparator.comparing(Item::getSort).thenComparing(Item::getId))
                .map(Item::getId).toList();
        if (current.equals(requested)) {
            return;
        }
        if (!current.equals(expected)) {
            throw orderConflict();
        }

        Map<Long, Long> currentSorts = new HashMap<>();
        items.forEach(item -> currentSorts.put(item.getId(), item.getSort()));
        List<ItemSortUpdateBO> updates = new ArrayList<>();
        for (int index = 0; index < requested.size(); index++) {
            Long id = requested.get(index);
            long sort = index + 1L;
            if (currentSorts.get(id) != sort) {
                updates.add(new ItemSortUpdateBO(id, sort));
            }
        }
        if (!updates.isEmpty()) {
            itemMapper.updateSorts(params.getProjectId(), updates);
        }
    }

    private AppException orderConflict() {
        return new AppException(ResultCode.OPERATION_FAIL, "项目列表或顺序已变化，请重新加载后再试");
    }

    @Transactional(rollbackFor = Exception.class)
    public ItemCreateResultBO createProjectItem(ItemCreateParamsBO params) {
        lockProjectCreator(params.getProjectId(), params.getCreatorId(), params.getOrgId(),
                params.isAllowAdminOverride());
        java.util.concurrent.atomic.AtomicReference<Long> createdId = new java.util.concurrent.atomic.AtomicReference<>();
        List<ItemCreatedNodeResultBO> nodes = itemTaskFlowInitializer.initializeForItem(params, now -> {
            Item created = insertItem(params, now);
            createdId.set(created.getId());
            return created;
        });
        return new ItemCreateResultBO(createdId.get(), nodes);
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateProjectItem(ItemUpdateParamsBO params) {
        lockProjectCreator(params.getProjectId(), params.getUserId(), params.getOrgId(),
                params.isAllowAdminOverride());
        Item item = requireItem(params.getProjectId(), params.getItemId());
        String normalizedTitle = params.getTitle().trim();
        LocalDateTime now = LocalDateTime.now(clock);
        int updated = itemMapper.updateTitleById(item.getId(), params.getProjectId(), normalizedTitle, now);
        if (updated == 0) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "项目不存在");
        }
        if (!java.util.Objects.equals(item.getTitle(), normalizedTitle)) {
            eventPublisher.publishEvent(new DeletionTargetRenamedEvent(
                    params.getOrgId(), DeletionTargetType.ITEM, item.getId(), normalizedTitle, now));
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteProjectItem(ItemDeleteParamsBO params) {
        lockProjectCreator(params.getProjectId(), params.getUserId(), params.getOrgId(),
                params.isAllowAdminOverride());
        // 与提交共用任务流锁，并在首次普通读取前加锁，避免等待首次提交后仍读到旧的“无提交”快照。
        itemTaskFlowMapper.selectOne(new LambdaQueryWrapper<ItemTaskFlow>()
                .eq(ItemTaskFlow::getItemId, params.getItemId())
                .eq(ItemTaskFlow::getProjectId, params.getProjectId())
                .last("FOR UPDATE"));
        Item item = requireItem(params.getProjectId(), params.getItemId());
        if (hasSubmissionRecord(item.getId())) {
            throw new AppException(ResultCode.PARAM_ERROR, "项目存在提交记录，请提交删除申请");
        }
        softDeleteItem(item);
    }

    @Transactional(rollbackFor = Exception.class)
    public void completeProjectItem(ItemCompleteParamsBO params) {
        lockProjectCreator(params.getProjectId(), params.getUserId(), params.getOrgId(),
                params.isAllowAdminOverride());
        Item item = requireItem(params.getProjectId(), params.getItemId());
        if (item.getStatus() == ItemStatus.COMPLETED) {
            return;
        }
        // 与重置、打回共用任务流锁，避免校验通过后任务被改回未完成。
        itemTaskFlowMapper.selectOne(new LambdaQueryWrapper<ItemTaskFlow>()
                .eq(ItemTaskFlow::getItemId, item.getId())
                .eq(ItemTaskFlow::getProjectId, item.getProjectId())
                .last("FOR UPDATE"));
        List<TaskInstance> instances = taskInstanceMapper.selectList(new LambdaQueryWrapper<TaskInstance>()
                .select(TaskInstance::getId, TaskInstance::getStatus)
                .eq(TaskInstance::getItemId, item.getId())
                .orderByAsc(TaskInstance::getId)
                .last("FOR UPDATE"));
        if (instances.isEmpty() || instances.stream().anyMatch(
                instance -> instance.getStatus() != TaskInstanceStatus.COMPLETED)) {
            throw new AppException(ResultCode.OPERATION_FAIL, "项目中所有任务完成后才能标记完成");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        int updated = itemMapper.update(null,
                new LambdaUpdateWrapper<Item>()
                        .eq(Item::getId, item.getId())
                        .eq(Item::getStatus, ItemStatus.IN_PROGRESS)
                        .set(Item::getStatus, ItemStatus.COMPLETED)
                        .set(Item::getCompletedAt, now)
                        .set(Item::getUpdatedAt, now));
        if (updated == 0) {
            Item current = requireItem(params.getProjectId(), params.getItemId());
            if (current.getStatus() != ItemStatus.COMPLETED) {
                throw new AppException(ResultCode.OPERATION_FAIL, "项目状态已变化，请刷新后重试");
            }
            return; // skipcq: TCV-001 并发重复完成幂等退出分支
        }
        publishItemCompletedEvent(item, params.getUserId(), now);
    }

    private void publishItemCompletedEvent(Item item, Long actorUserId, LocalDateTime occurredAt) {
        Project project = projectMapper.selectById(item.getProjectId());
        if (project == null) {
            return;
        }
        UserSummaryBO actor = userSummaryResolver.resolveByIds(List.of(actorUserId)).get(actorUserId);
        String actorNickname = actor != null ? DomainEventPayloads.normalizeNickname(actor.nickname()) : null;
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("project", DomainEventPayloads.projectRef(project.getId(), project.getTitle(), project.getCoverFileId()));
        payload.put("item", DomainEventPayloads.itemRef(item.getId(), item.getTitle()));
        payload.put("completedAt", occurredAt.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        domainEventBus.publish(DomainEvent.builder()
                .orgId(project.getOrgId())
                .eventType(WebhookEventCatalog.ITEM_COMPLETED)
                .actorId(actorUserId)
                .actorNickname(actorNickname)
                .resourceType("item")
                .resourceId(item.getId())
                .payload(payload)
                .occurredAt(occurredAt)
                .build());
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteProjectItemForReview(Long projectId, Long itemId, Long orgId) {
        projectService.lockEnabledProject(new ProjectAccessParamsBO(projectId, orgId));
        softDeleteItem(requireItem(projectId, itemId));
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteProjectItemsForReview(Long projectId, Long orgId) {
        projectService.lockEnabledProject(new ProjectAccessParamsBO(projectId, orgId));
        List<Item> items = itemMapper.selectList(new LambdaQueryWrapper<Item>().eq(Item::getProjectId, projectId));
        for (Item item : items) {
            softDeleteItem(item);
        }
    }

    public boolean hasProjectItems(Long projectId) {
        return itemMapper.selectCount(new LambdaQueryWrapper<Item>().eq(Item::getProjectId, projectId)) > 0;
    }

    public String requireItemTitle(Long projectId, Long itemId) {
        return requireItem(projectId, itemId).getTitle();
    }

    private void markSubmissionRecords(List<ProjectItemListResultBO> list) {
        List<Long> itemIds = list.stream().map(ProjectItemListResultBO::getId).toList();
        Set<Long> itemsWithRecord = new HashSet<>(taskSubmissionMapper.selectItemIdsWithSubmissionHistory(itemIds));
        list.forEach(item -> item.setHasSubmissionRecord(itemsWithRecord.contains(item.getId())));
    }

    public boolean hasSubmissionRecord(Long itemId) {
        return !taskSubmissionMapper.selectItemIdsWithSubmissionHistory(List.of(itemId)).isEmpty();
    }

    private Item requireItem(Long projectId, Long itemId) {
        Item item = itemMapper.selectById(itemId);
        if (item == null || !item.getProjectId().equals(projectId)) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "项目不存在");
        }
        return item;
    }

    private void softDeleteItem(Item item) {
        LocalDateTime now = LocalDateTime.now(clock);
        int updated = itemMapper.update(null,
                new LambdaUpdateWrapper<Item>()
                        .eq(Item::getId, item.getId())
                        .set(Item::getDeletedAt, now)
                        .set(Item::getUpdatedAt, now));
        if (updated == 0) {
            throw new AppException(ResultCode.OPERATION_FAIL, "项目已删除，不可重复操作");
        }

        itemTaskFlowMapper.update(null,
                new LambdaUpdateWrapper<ItemTaskFlow>()
                        .eq(ItemTaskFlow::getItemId, item.getId())
                        .set(ItemTaskFlow::getDeletedAt, now)
                        .set(ItemTaskFlow::getUpdatedAt, now));
        itemTaskNodeMapper.update(null,
                new LambdaUpdateWrapper<ItemTaskNode>()
                        .eq(ItemTaskNode::getItemId, item.getId())
                        .set(ItemTaskNode::getDeletedAt, now)
                        .set(ItemTaskNode::getUpdatedAt, now));
        taskInstanceMapper.update(null,
                new LambdaUpdateWrapper<TaskInstance>()
                        .eq(TaskInstance::getItemId, item.getId())
                        .set(TaskInstance::getDeletedAt, now)
                        .set(TaskInstance::getUpdatedAt, now));
        taskTemplateMapper.update(null,
                new LambdaUpdateWrapper<TaskTemplate>()
                        .eq(TaskTemplate::getId, item.getTaskTemplateId())
                        .gt(TaskTemplate::getRefCount, 0)
                        .setSql("ref_count = ref_count - 1")
                        .set(TaskTemplate::getUpdatedAt, now));
    }


    private void checkProjectCreator(Long projectId, Long userId, Long orgId, boolean allowAdminOverride) {
        Project project = projectMapper.selectById(projectId);
        if (project == null || !project.getOrgId().equals(orgId)
                || project.getResourceStatus() != Status.ENABLED) {
            throw new AppException(ResultCode.DATA_NOT_EXIT);
        }
        rejectUnlessManager(projectId, project.getLeaderId(), userId, orgId, allowAdminOverride);
    }

    private Item insertItem(ItemCreateParamsBO params, LocalDateTime now) {
        Item lastItem = itemMapper.selectOne(new LambdaQueryWrapper<Item>()
                .select(Item::getSort)
                .eq(Item::getProjectId, params.getProjectId())
                .orderByDesc(Item::getSort)
                .last("LIMIT 1"));
        long nextSort = lastItem == null ? 1L : lastItem.getSort() + 1L;
        Item item = Item.builder()
                .projectId(params.getProjectId())
                .title(params.getTitle())
                .sort(nextSort)
                .taskTemplateId(params.getTaskTemplateId())
                .status(ItemStatus.IN_PROGRESS)
                .creatorId(params.getCreatorId())
                .createdAt(now)
                .updatedAt(now)
                .build();
        itemMapper.insert(item);
        publishItemCreatedEvent(item, now);
        return item;
    }

    private void publishItemCreatedEvent(Item item, LocalDateTime occurredAt) {
        Project project = projectMapper.selectById(item.getProjectId());
        if (project == null) {
            return;
        }
        TaskTemplate template = taskTemplateMapper.selectById(item.getTaskTemplateId());
        UserSummaryBO creator = userSummaryResolver.resolveByIds(List.of(item.getCreatorId())).get(item.getCreatorId());
        String creatorNickname = creator != null ? DomainEventPayloads.normalizeNickname(creator.nickname()) : null;
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("project", DomainEventPayloads.projectRef(project.getId(), project.getTitle(), project.getCoverFileId()));
        payload.put("itemId", Long.toString(item.getId()));
        payload.put("title", item.getTitle());
        payload.put("taskTemplate", DomainEventPayloads.idNameRef(
                item.getTaskTemplateId(), template != null ? template.getName() : null));
        payload.put("creator", DomainEventPayloads.userRef(item.getCreatorId(), creatorNickname));
        domainEventBus.publish(DomainEvent.builder()
                .orgId(project.getOrgId())
                .eventType(WebhookEventCatalog.ITEM_CREATED)
                .actorId(item.getCreatorId())
                .actorNickname(creatorNickname)
                .resourceType("item")
                .resourceId(item.getId())
                .payload(payload)
                .occurredAt(occurredAt)
                .build());
    }

    private void lockProjectCreator(Long projectId, Long userId, Long orgId, boolean allowAdminOverride) {
        Long leaderId = projectService.lockEnabledProject(new ProjectAccessParamsBO(projectId, orgId))
                .effectiveLeaderId();
        rejectUnlessManager(projectId, leaderId, userId, orgId, allowAdminOverride);
    }

    private void rejectUnlessManager(Long projectId, Long leaderId, Long userId, Long orgId, boolean allowAdminOverride) {
        if (!leaderId.equals(userId)
                && !projectService.isPlanningManager(projectId, leaderId, userId, orgId, allowAdminOverride)) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION);
        }
    }
}
