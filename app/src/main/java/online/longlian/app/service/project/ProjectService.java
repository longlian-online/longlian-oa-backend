package online.longlian.app.service.project;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import online.longlian.app.common.mybatis.OffsetPage;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.util.PageResults;
import online.longlian.app.mapper.ItemMapper;
import online.longlian.app.mapper.ProjectMaintainerMapper;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.mapper.ProjectTypeMapper;
import online.longlian.app.mapper.ProjectWorkshopMapper;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.project.ProjectProgressBO;
import online.longlian.app.pojo.bo.project.ProjectMemberKeysetItemBO;
import online.longlian.app.pojo.bo.project.ProjectMemberKeysetParamsBO;
import online.longlian.app.pojo.bo.project.ProjectMemberKeysetResultBO;
import online.longlian.app.pojo.bo.project.ProjectMemberListParamsBO;
import online.longlian.app.pojo.bo.project.ProjectMemberResultBO;
import online.longlian.app.pojo.bo.project.ProjectTransferLeaderParamsBO;
import online.longlian.app.pojo.bo.project.ProjectMemberSubmissionStatBO;
import online.longlian.app.pojo.bo.common.DeletionTargetRenamedEvent;
import online.longlian.app.pojo.bo.common.OrganizationMemberDetailsResultBO;
import online.longlian.app.pojo.bo.project.ProjectAccessParamsBO;
import online.longlian.app.pojo.bo.project.ProjectAccessResultBO;
import online.longlian.app.pojo.bo.project.ProjectCreateParamsBO;
import online.longlian.app.pojo.bo.project.ProjectDeleteParamsBO;
import online.longlian.app.pojo.bo.project.ProjectDetailResultBO;
import online.longlian.app.pojo.bo.project.ProjectListParamsBO;
import online.longlian.app.pojo.bo.project.ProjectListResultBO;
import online.longlian.app.pojo.bo.project.ProjectPatchParamsBO;
import online.longlian.app.pojo.bo.project.ProjectSearchResultBO;
import online.longlian.app.pojo.bo.project.ProjectUpdateParamsBO;
import online.longlian.app.pojo.bo.project.workshop.ProjectWorkshopAddParamsBO;
import online.longlian.app.pojo.bo.project.workshop.ProjectWorkshopAddResultBO;
import online.longlian.app.pojo.bo.project.workshop.ProjectWorkshopRemoveParamsBO;
import online.longlian.app.pojo.bo.workflow.mytask.ProjectClaimedTaskParamsBO;
import online.longlian.app.pojo.bo.common.ResourceBindParamsBO;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.ProjectMaintainer;
import online.longlian.app.pojo.entity.ProjectType;
import online.longlian.app.pojo.entity.ProjectWorkshop;
import online.longlian.app.pojo.bo.project.type.ProjectTypeCustomFieldResultBO;
import online.longlian.app.pojo.bo.project.ProjectTypeInfoResultBO;
import online.longlian.app.infra.event.DomainEvent;
import online.longlian.app.infra.event.DomainEventBus;
import online.longlian.app.infra.event.DomainEventPayloads;
import online.longlian.app.infra.webhook.WebhookEventCatalog;
import online.longlian.app.pojo.bo.common.UserSummaryBO;
import online.longlian.app.service.user.UserSummaryResolver;
import online.longlian.app.infra.storage.ImageResizePreset;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.app.service.project.type.ProjectTypeCustomFormService;
import online.longlian.app.service.workflow.task.ProjectMemberSubmissionStats;
import online.longlian.app.usecase.mytask.ClaimedTaskLoadService;
import online.longlian.app.usecase.notification.InboxNotificationService;
import online.longlian.app.pojo.bo.notification.NotificationBatchCreateParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationCreateBO;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.common.enumeration.DeletionTargetType;
import online.longlian.common.enumeration.InboxNotificationKind;
import online.longlian.common.enumeration.ProjectStatus;
import online.longlian.common.enumeration.Status;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class ProjectService {

    private final ProjectMapper projectMapper;
    private final ProjectTypeMapper projectTypeMapper;
    private final ProjectWorkshopMapper projectWorkshopMapper;
    private final ProjectMaintainerMapper projectMaintainerMapper;
    private final ItemMapper itemMapper;
    private final ResourceService resourceService;
    private final ProjectQueryBuilder projectQueryBuilder;
    private final ProjectAssembler projectAssembler;
    private final ProjectProgressHandler projectProgressHandler;
    private final ProjectTypeCustomFormService projectTypeCustomFormService;
    private final ProjectAttachmentHandler projectAttachmentHandler;
    private final OrganizationMembershipService organizationMembershipService;
    private final PlanningAccessPolicy planningAccessPolicy;
    private final ClaimedTaskLoadService claimedTaskLoadService;
    private final ProjectMemberSubmissionStats projectMemberSubmissionStats;
    private final DomainEventBus domainEventBus;
    private final UserSummaryResolver userSummaryResolver;
    private final InboxNotificationService inboxNotificationService;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    public PageResultBO<ProjectMemberResultBO> getProjectMembers(ProjectMemberListParamsBO params) {
        Project project = getVisibleProject(params.getProjectId(), params.getOrgId());
        List<Long> userIds = projectWorkshopMapper.selectList(new LambdaQueryWrapper<ProjectWorkshop>()
                        .eq(ProjectWorkshop::getProjectId, params.getProjectId()))
                .stream().map(ProjectWorkshop::getUserId).distinct().toList();
        // 先过滤已删除的组织成员及用户，再按「负责人 → 维护者 → 普通成员、同层按 userId 升序」排序后分页，确保 total 和页内条数都基于当前成员。
        java.util.Set<Long> maintainerIds = projectMaintainerMapper.listByProjectId(params.getProjectId()).stream()
                .map(ProjectMaintainer::getUserId)
                .collect(java.util.stream.Collectors.toSet());
        List<OrganizationMemberDetailsResultBO> members = organizationMembershipService.listMemberProfiles(params.getOrgId(), userIds)
                .stream()
                .sorted(java.util.Comparator
                        .comparingInt((OrganizationMemberDetailsResultBO member) -> memberRoleRank(
                                project.getLeaderId(), maintainerIds, member.userId()))
                        .thenComparingLong(OrganizationMemberDetailsResultBO::userId))
                .toList();
        long offset = ((long) params.getPage().getPageNum() - 1) * params.getPage().getPageSize();
        List<OrganizationMemberDetailsResultBO> page = members.stream().skip(offset).limit(params.getPage().getPageSize()).toList();
        List<Long> avatarIds = page.stream().map(OrganizationMemberDetailsResultBO::avatarFileId)
                .filter(id -> id != null && id > 0).distinct().toList();
        Map<Long, String> avatars = ImageResizePreset.AVATAR.apply(resourceService.getResourceReadUrls(avatarIds));
        Map<Long, ProjectMemberSubmissionStatBO> submissionStats = projectMemberSubmissionStats.forMembers(
                params.getProjectId(), page.stream().map(OrganizationMemberDetailsResultBO::userId).toList());
        List<ProjectMemberResultBO> results = page.stream().map(member -> {
            String avatarUrl = member.avatarFileId() == null ? null : avatars.get(member.avatarFileId());
            ProjectMemberSubmissionStatBO stat = submissionStats.get(member.userId());
            boolean isLeader = Objects.equals(project.getLeaderId(), member.userId());
            boolean isMaintainer = !isLeader && maintainerIds.contains(member.userId());
            return new ProjectMemberResultBO(member.userId(), member.nickname(),
                    avatarUrl, Objects.equals(project.getCreatorId(), member.userId()),
                    isLeader, isMaintainer,
                    stat == null ? null : stat.lastSubmittedAt(), stat == null ? 0 : stat.completedCount());
        }).toList();
        return new PageResultBO<>(results, (long) members.size());
    }

    public ProjectMemberKeysetResultBO getProjectMembersKeyset(ProjectMemberKeysetParamsBO params) {
        Project project = getVisibleProject(params.projectId(), params.orgId());
        List<ProjectWorkshop> workshopRows = projectWorkshopMapper.selectList(new LambdaQueryWrapper<ProjectWorkshop>()
                .eq(ProjectWorkshop::getProjectId, params.projectId())
                .orderByAsc(ProjectWorkshop::getUserId)
                .orderByAsc(ProjectWorkshop::getId));
        if (workshopRows.isEmpty()) {
            return new ProjectMemberKeysetResultBO(List.of(), null, false);
        }
        // 与 getProjectMembers 同口径：先过滤已删除的组织成员及用户，再按键集取窗
        Map<Long, ProjectWorkshop> joinedByUser = new LinkedHashMap<>();
        for (ProjectWorkshop row : workshopRows) {
            joinedByUser.putIfAbsent(row.getUserId(), row);
        }
        List<OrganizationMemberDetailsResultBO> members = organizationMembershipService.listMemberProfiles(
                params.orgId(), List.copyOf(joinedByUser.keySet()));
        List<OrganizationMemberDetailsResultBO> window = members.stream()
                .filter(member -> params.afterUserId() == null || member.userId() > params.afterUserId())
                .limit((long) params.limit() + 1)
                .toList();
        boolean hasMore = window.size() > params.limit();
        List<OrganizationMemberDetailsResultBO> page = hasMore ? window.subList(0, params.limit()) : window;
        if (page.isEmpty()) {
            return new ProjectMemberKeysetResultBO(List.of(), null, false);
        }
        java.util.Set<Long> maintainerIds = projectMaintainerMapper.listByProjectId(params.projectId()).stream()
                .map(ProjectMaintainer::getUserId)
                .collect(java.util.stream.Collectors.toSet());
        Map<Long, ProjectMemberSubmissionStatBO> stats = projectMemberSubmissionStats.forMembers(
                params.projectId(), page.stream().map(OrganizationMemberDetailsResultBO::userId).toList());
        List<ProjectMemberKeysetItemBO> items = page.stream().map(member -> {
            ProjectMemberSubmissionStatBO stat = stats.get(member.userId());
            ProjectWorkshop joined = joinedByUser.get(member.userId());
            boolean isLeader = Objects.equals(project.getLeaderId(), member.userId());
            boolean isMaintainer = !isLeader && maintainerIds.contains(member.userId());
            return new ProjectMemberKeysetItemBO(member.userId(), member.nickname(),
                    joined == null ? null : joined.getCreatedAt(),
                    Objects.equals(project.getCreatorId(), member.userId()),
                    isLeader,
                    isMaintainer,
                    stat == null ? 0 : stat.completedCount(),
                    stat == null ? null : stat.lastSubmittedAt());
        }).toList();
        return new ProjectMemberKeysetResultBO(items, page.get(page.size() - 1).userId(), hasMore);
    }

    public List<ProjectTypeInfoResultBO> getProjectTypes(Long orgId) {
        List<ProjectType> types = projectTypeMapper.selectList(
                new LambdaQueryWrapper<ProjectType>()
                        .eq(ProjectType::getOrgId, orgId)
                        .eq(ProjectType::getStatus, Status.ENABLED)
                        .orderByDesc(ProjectType::getPriority)
                        .orderByAsc(ProjectType::getId)
        );
        if (types.isEmpty()) {
            return List.of();
        }
        Map<Long, List<ProjectTypeCustomFieldResultBO>> forms = projectTypeCustomFormService.listByTypeIds(
                orgId, types.stream().map(ProjectType::getId).toList());
        return types.stream()
                .map(type -> ProjectTypeInfoResultBO.builder()
                        .id(type.getId())
                        .name(type.getName())
                        .customFields(forms.getOrDefault(type.getId(), List.of()).stream()
                                .map(field -> ProjectTypeCustomFieldResultBO.builder()
                                        .presetFieldId(field.getPresetFieldId())
                                        .name(field.getName())
                                        .required(field.getRequired())
                                        .build())
                                .toList())
                        .build())
                .toList();
    }

    public PageResultBO<ProjectListResultBO> getProjectList(ProjectListParamsBO params) {
        Long typeId = null;
        if (StringUtils.hasText(params.getProjectType())) {
            ProjectType projectType = projectTypeMapper.selectOne(
                    new LambdaQueryWrapper<ProjectType>()
                            .eq(ProjectType::getOrgId, params.getOrgId())
                            .eq(ProjectType::getName, params.getProjectType().trim())
                            .eq(ProjectType::getStatus, Status.ENABLED)
                            .last("LIMIT 1")
            );
            if (projectType == null) {
                throw new AppException(ResultCode.PARAM_ERROR, "企划类型不存在或已禁用");
            }
            typeId = projectType.getId();
        }

        if (StringUtils.hasText(params.getKeyword())) {
            return searchProjects(params, typeId);
        }

        Page<Project> page = buildWindow(params);
        LambdaQueryWrapper<Project> queryWrapper = projectQueryBuilder.buildListQuery(params, typeId);
        Page<Project> projectPage = projectMapper.selectPage(page, queryWrapper);
        return PageResults.fromBatch(projectPage, projects -> projectAssembler.assembleList(projects, params.getOrgId()));
    }

    private PageResultBO<ProjectListResultBO> searchProjects(ProjectListParamsBO params, Long typeId) {
        Page<ProjectSearchResultBO> page = buildWindow(params);
        Page<ProjectSearchResultBO> searchPage = projectMapper.selectSearchPage(
                page, ProjectSearchSupport.buildParams(params, typeId));
        return PageResults.fromBatch(searchPage, records -> {
            List<ProjectListResultBO> results = projectAssembler.assembleList(
                    records.stream().map(ProjectSearchResultBO::getProject).toList(), params.getOrgId());
            for (int i = 0; i < results.size(); i++) {
                ProjectListResultBO result = results.get(i);
                result.setMetadata(ProjectSearchSupport.prioritizeMetadata(
                        result.getMetadata(), records.get(i).getMatchedMetadataPaths()));
            }
            return results;
        });
    }

    /** 显式 offset 优先：传入 pageOffset 时以绝对偏移取窗，供各页条数不一致的分页使用 */
    private <T> Page<T> buildWindow(ProjectListParamsBO params) {
        if (params.getPageOffset() != null) {
            return new OffsetPage<>(params.getPage().getPageSize(), params.getPageOffset());
        }
        return new Page<>(params.getPage().getPageNum(), params.getPage().getPageSize());
    }

    public ProjectDetailResultBO getProjectDetail(Long projectId, Long userId, Long orgId) {
        Project project = getVisibleProject(projectId, orgId);

        String coverUrl = null;
        if (project.getCoverFileId() != null && project.getCoverFileId() > 0) {
            coverUrl = resourceService.getResourceReadUrl(project.getCoverFileId());
        }
        String thumbnailUrl = null;
        if (project.getThumbnailFileId() != null && project.getThumbnailFileId() > 0) {
            thumbnailUrl = resourceService.getResourceReadUrl(project.getThumbnailFileId());
        }

        String typeName = null;
        if (project.getTypeId() != null) {
            ProjectType projectType = projectTypeMapper.selectById(project.getTypeId());
            typeName = projectType != null ? projectType.getName() : null;
        }

        boolean isCreator = project.getCreatorId().equals(userId);
        boolean isLeader = project.getLeaderId().equals(userId);
        boolean isMaintainer = !isLeader && planningAccessPolicy.isMaintainer(projectId, userId);

        boolean inWorkshop = projectWorkshopMapper.selectCount(
                new LambdaQueryWrapper<ProjectWorkshop>()
                        .eq(ProjectWorkshop::getProjectId, projectId)
                        .eq(ProjectWorkshop::getUserId, userId)
        ) > 0;

        ProjectProgressBO progress = projectProgressHandler.computeProgress(projectId);
        boolean hasItems = itemMapper.selectCount(new LambdaQueryWrapper<Item>()
                .eq(Item::getProjectId, projectId)) > 0;
        List<Long> participantIds = java.util.stream.Stream.of(project.getCreatorId(), project.getLeaderId())
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, UserSummaryBO> summaries = userSummaryResolver.resolveByIds(participantIds);
        UserSummaryBO creatorSummary = summaries.get(project.getCreatorId());
        UserSummaryBO leaderSummary = summaries.get(project.getLeaderId());

        return ProjectDetailResultBO.builder()
                .id(project.getId())
                .title(project.getTitle())
                .alias(project.getAlias())
                .coverUrl(coverUrl)
                .thumbnailUrl(thumbnailUrl)
                .typeId(project.getTypeId())
                .typeName(typeName)
                .metadata(project.getMetadata())
                .description(project.getDescription())
                .status(project.getStatus())
                .progressPercent(progress.getProgressPercent())
                .claimedTaskCount(progress.getClaimedTaskCount())
                .pendingTaskCount(progress.getPendingTaskCount())
                .inWorkshop(inWorkshop)
                .creatorId(project.getCreatorId())
                .creatorNickname(creatorSummary == null ? null : DomainEventPayloads.normalizeNickname(creatorSummary.nickname()))
                .leaderId(project.getLeaderId())
                .leaderNickname(leaderSummary == null ? null : DomainEventPayloads.normalizeNickname(leaderSummary.nickname()))
                .isCreator(isCreator)
                .isLeader(isLeader)
                .isMaintainer(isMaintainer)
                .canManage(planningAccessPolicy.isManager(project, userId))
                .canAdminister(planningAccessPolicy.canAdminister(project, userId))
                .hasItems(hasItems)
                .createdAt(project.getCreatedAt())
                .updatedAt(project.getUpdatedAt())
                .build();
    }

    @Transactional(rollbackFor = Exception.class)
    public Long createProject(ProjectCreateParamsBO params) {
        ProjectType projectType = requireEnabledType(params.getTypeId(), params.getOrgId());
        ProjectMetadataValidator.validate(params.getMetadata());
        requireCustomFields(params.getOrgId(), params.getTypeId(), params.getMetadata());

        LocalDateTime now = LocalDateTime.now(clock);
        Project project = Project.builder()
                .orgId(params.getOrgId())
                .typeId(params.getTypeId())
                .title(params.getTitle())
                .alias(params.getAlias())
                .metadata(params.getMetadata())
                .coverFileId(params.getCoverFileId())
                .thumbnailFileId(params.getThumbnailFileId())
                .description(params.getDescription())
                .status(ProjectStatus.IN_PROGRESS)
                .resourceStatus(Status.ENABLED)
                .creatorId(params.getCreatorId())
                .leaderId(params.getCreatorId())
                .createdAt(now)
                .updatedAt(now)
                .build();
        projectMapper.insert(project);
        resourceService.bindBizResource(ResourceBindParamsBO.builder()
                .resourceId(params.getCoverFileId())
                .bizType("cover")
                .bizId(project.getId())
                .creatorId(params.getCreatorId())
                .orgId(params.getOrgId())
                .build());
        if (params.getThumbnailFileId() != null) {
            resourceService.bindBizResource(ResourceBindParamsBO.builder()
                    .resourceId(params.getThumbnailFileId())
                    .bizType("thumbnail")
                    .bizId(project.getId())
                    .creatorId(params.getCreatorId())
                    .orgId(params.getOrgId())
                    .build());
        }
        projectProgressHandler.addToWorkshop(ProjectWorkshopAddParamsBO.builder()
                .projectId(project.getId())
                .userId(params.getCreatorId())
                .orgId(params.getOrgId())
                .build());
        publishProjectCreatedEvent(project, projectType, params.getCreatorId(), now);
        return project.getId();
    }

    private void publishProjectCreatedEvent(Project project, ProjectType projectType, Long creatorId, LocalDateTime occurredAt) {
        UserSummaryBO creator = userSummaryResolver.resolveByIds(List.of(creatorId)).get(creatorId);
        String creatorNickname = creator != null ? DomainEventPayloads.normalizeNickname(creator.nickname()) : null;
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("projectId", Long.toString(project.getId()));
        payload.put("title", project.getTitle());
        if (project.getCoverFileId() != null) {
            payload.put("coverFileId", Long.toString(project.getCoverFileId()));
        }
        payload.put("projectType", DomainEventPayloads.idNameRef(projectType.getId(), projectType.getName()));
        payload.put("creator", DomainEventPayloads.userRef(creatorId, creatorNickname));
        domainEventBus.publish(DomainEvent.builder()
                .orgId(project.getOrgId())
                .eventType(WebhookEventCatalog.PROJECT_CREATED)
                .actorId(creatorId)
                .actorNickname(creatorNickname)
                .resourceType("project")
                .resourceId(project.getId())
                .payload(payload)
                .occurredAt(occurredAt)
                .build());
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateProject(ProjectUpdateParamsBO params) {
        Project project = getVisibleProject(params.getProjectId(), params.getOrgId());
        planningAccessPolicy.requireManager(project, params.getUserId(), params.isAllowAdminOverride(),
                "仅企划负责人、维护者或具备企划代管权限的成员可编辑企划");
        applyProjectMutation(project, params.getOrgId(), params.getUserId(),
                params.getTitle(), params.getAlias(), params.getMetadata(), params.getDescription(),
                params.getTypeId(), params.getCoverFileId(), params.getThumbnailFileId(), params.getStatus());
    }

    @Transactional(rollbackFor = Exception.class)
    public void patchProject(ProjectPatchParamsBO params) {
        Project project = getVisibleProject(params.getProjectId(), params.getOrgId());
        planningAccessPolicy.requireManager(project, params.getUserId(), params.isAllowAdminOverride(),
                "仅企划负责人、维护者或具备企划代管权限的成员可编辑企划");
        String nextTitle = params.getTitle() != null ? params.getTitle() : project.getTitle();
        String nextAlias = params.getAlias() != null ? params.getAlias() : project.getAlias();
        String nextDescription = params.getDescription() != null ? params.getDescription() : project.getDescription();
        String nextMetadata = ProjectMetadataCodec.merge(
                project.getMetadata(), params.getTags(), params.getCustomFields());
        applyProjectMutation(project, params.getOrgId(), params.getUserId(),
                nextTitle, nextAlias, nextMetadata, nextDescription,
                params.getTypeId(), params.getCoverFileId(), params.getThumbnailFileId(), params.getStatus());
    }

    private void applyProjectMutation(Project project, Long orgId, Long userId,
                                      String title, String alias, String metadata, String description,
                                      Long requestedTypeId, Long coverFileId, Long thumbnailFileId,
                                      ProjectStatus status) {
        ProjectMetadataValidator.validate(metadata);
        if (status == ProjectStatus.ARCHIVED) {
            throw new AppException(ResultCode.PARAM_ERROR, "不允许将企划修改为已归档状态");
        }
        if (requestedTypeId != null) {
            requireEnabledType(requestedTypeId, orgId);
        }
        Long effectiveTypeId = requestedTypeId != null ? requestedTypeId : project.getTypeId();
        requireCustomFields(orgId, effectiveTypeId, metadata);

        LocalDateTime now = LocalDateTime.now(clock);
        projectMapper.update(null,
                new LambdaUpdateWrapper<Project>()
                        .eq(Project::getId, project.getId())
                        .set(Project::getTitle, title)
                        .set(Project::getAlias, alias)
                        .set(Project::getMetadata, metadata)
                        .set(Project::getDescription, description)
                        .set(requestedTypeId != null, Project::getTypeId, requestedTypeId)
                        .set(coverFileId != null, Project::getCoverFileId, coverFileId)
                        .set(thumbnailFileId != null, Project::getThumbnailFileId, thumbnailFileId)
                        .set(status != null, Project::getStatus, status)
                        .set(Project::getUpdatedAt, now)
        );
        if (coverFileId != null && !coverFileId.equals(project.getCoverFileId())) {
            resourceService.bindBizResource(ResourceBindParamsBO.builder()
                    .resourceId(coverFileId)
                    .bizType("cover")
                    .bizId(project.getId())
                    .creatorId(userId)
                    .orgId(orgId)
                    .build());
        }
        if (thumbnailFileId != null && !thumbnailFileId.equals(project.getThumbnailFileId())) {
            resourceService.bindBizResource(ResourceBindParamsBO.builder()
                    .resourceId(thumbnailFileId)
                    .bizType("thumbnail")
                    .bizId(project.getId())
                    .creatorId(userId)
                    .orgId(orgId)
                    .build());
        }
        if (!Objects.equals(project.getTitle(), title)) {
            eventPublisher.publishEvent(new DeletionTargetRenamedEvent(
                    orgId, DeletionTargetType.PROJECT, project.getId(), title, now));
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public ProjectWorkshopAddResultBO addToWorkshop(ProjectWorkshopAddParamsBO params) {
        getVisibleProject(params.getProjectId(), params.getOrgId());
        return projectProgressHandler.addToWorkshop(params);
    }

    @Transactional(rollbackFor = Exception.class)
    public void removeFromWorkshop(ProjectWorkshopRemoveParamsBO params) {
        Project project = getVisibleProject(params.getProjectId(), params.getOrgId());
        if (project.getLeaderId().equals(params.getUserId())) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "企划负责人不能退出企划");
        }
        // 先锁定成员关联，再当前读检查责任；接取/分配在同一事务中确认关联，避免退出漏掉并发接取。
        projectWorkshopMapper.update(null,
                new LambdaUpdateWrapper<ProjectWorkshop>()
                        .eq(ProjectWorkshop::getProjectId, params.getProjectId())
                        .eq(ProjectWorkshop::getUserId, params.getUserId())
                        .set(ProjectWorkshop::getDeletedAt, LocalDateTime.now(clock))
        );
        if (claimedTaskLoadService.hasClaimedTasksInProject(ProjectClaimedTaskParamsBO.builder()
                .projectId(params.getProjectId()).assigneeId(params.getUserId()).build())) {
            throw new AppException(ResultCode.OPERATION_FAIL, "还有未完成的任务，请先提交或放弃后再退出企划");
        }
        projectMaintainerMapper.deleteByProjectIdAndUserId(params.getProjectId(), params.getUserId());
    }


    @Transactional(rollbackFor = Exception.class)
    public void deleteProject(ProjectDeleteParamsBO params) {
        Project project = getVisibleProject(params.getProjectId(), params.getOrgId());
        planningAccessPolicy.requireAdminister(project, params.getUserId(), params.isAllowAdminOverride(),
                "仅企划负责人或具备企划代管权限的成员可删除企划");
        if (itemMapper.selectCount(new LambdaQueryWrapper<Item>()
                .eq(Item::getProjectId, params.getProjectId())) > 0) {
            throw new AppException(ResultCode.PARAM_ERROR, "企划已存在项目，请提交删除申请");
        }
        projectMaintainerMapper.deleteByProjectId(params.getProjectId());
        projectAttachmentHandler.deleteProjectAttachments(params.getProjectId());
        projectMapper.deleteById(params.getProjectId());
    }

    public String requireCreatorProjectTitle(Long projectId, Long userId, Long orgId) {
        return requireCreatorProjectTitle(projectId, userId, orgId, true);
    }

    public String requireCreatorProjectTitle(Long projectId, Long userId, Long orgId, boolean allowAdminOverride) {
        Project project = getVisibleProject(projectId, orgId);
        planningAccessPolicy.requireAdminister(project, userId, allowAdminOverride,
                "仅企划负责人或具备企划代管权限的成员可删除企划");
        return project.getTitle();
    }

    @Transactional(rollbackFor = Exception.class)
    public void transferLeader(ProjectTransferLeaderParamsBO params) {
        Project project = planningAccessPolicy.lockAdministeredProject(
                params.getProjectId(), params.getOperatorId(), params.getOrgId(),
                params.isAllowAdminOverride(),
                params.isAllowAdminOverride() ? "仅企划负责人或具备企划代管权限的成员可转移企划负责人" : "仅企划负责人可转移企划负责人");
        if (Objects.equals(project.getLeaderId(), params.getNewLeaderId())) {
            throw new AppException(ResultCode.PARAM_ERROR, "该成员已是当前企划负责人");
        }
        organizationMembershipService.requireAssignableMember(params.getNewLeaderId(), params.getOrgId());
        LocalDateTime now = LocalDateTime.now(clock);
        projectMapper.update(null,
                new LambdaUpdateWrapper<Project>()
                        .eq(Project::getId, params.getProjectId())
                        .set(Project::getLeaderId, params.getNewLeaderId())
                        .set(Project::getUpdatedAt, now));
        // 若新负责人原为维护者则自动移出维护者表；原负责人不保留维护者权限。
        projectMaintainerMapper.deleteByProjectIdAndUserId(params.getProjectId(), params.getNewLeaderId());
        projectProgressHandler.addToWorkshop(ProjectWorkshopAddParamsBO.builder()
                .projectId(params.getProjectId())
                .userId(params.getNewLeaderId())
                .orgId(params.getOrgId())
                .build());
        if (!Objects.equals(params.getOperatorId(), params.getNewLeaderId())) {
            inboxNotificationService.createBatch(new NotificationBatchCreateParamsBO(
                    params.getOrgId(),
                    params.getOperatorId(),
                    List.of(new NotificationCreateBO(
                            params.getNewLeaderId(),
                            InboxNotificationKind.PROJECT_LEADER_TRANSFERRED,
                            params.getProjectId(),
                            IdWorker.getId(),
                            now))));
        }
    }

    public boolean isPlanningManager(Long creatorId, Long userId, Long orgId) {
        return planningAccessPolicy.isManager(creatorId, userId, orgId);
    }

    public boolean isPlanningManager(Long projectId, Long leaderId, Long userId, Long orgId, boolean allowAdminOverride) {
        return planningAccessPolicy.canManage(projectId, leaderId, userId, orgId, allowAdminOverride);
    }

    public boolean isPlanningManager(Long projectId, Long leaderId, Long userId, Long orgId) {
        return planningAccessPolicy.isManager(projectId, leaderId, userId, orgId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public ProjectAccessResultBO lockEnabledProject(ProjectAccessParamsBO params) {
        Project project = planningAccessPolicy.lockEnabledProject(params.getProjectId(), params.getOrgId());
        return new ProjectAccessResultBO(project.getCreatorId(), project.getLeaderId());
    }

    public ProjectAccessResultBO requireVisibleProject(ProjectAccessParamsBO params) {
        Project project = getVisibleProject(params.getProjectId(), params.getOrgId());
        return new ProjectAccessResultBO(project.getCreatorId(), project.getLeaderId());
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteProjectForReview(Long projectId, Long orgId) {
        Project project = getVisibleProject(projectId, orgId);
        projectMaintainerMapper.deleteByProjectId(projectId);
        projectAttachmentHandler.deleteProjectAttachments(projectId);
        projectMapper.deleteById(project.getId());
    }

    private static int memberRoleRank(Long leaderId, java.util.Set<Long> maintainerIds, Long userId) {
        if (Objects.equals(leaderId, userId)) {
            return 0;
        }
        return maintainerIds.contains(userId) ? 1 : 2;
    }

    private Project getVisibleProject(Long projectId, Long orgId) {
        return planningAccessPolicy.requireVisibleProject(projectId, orgId);
    }

    private void requireCustomFields(Long orgId, Long typeId, String metadata) {
        ProjectCustomFieldRequirements.requireSatisfied(
                metadata, projectTypeCustomFormService.requiredFieldNames(orgId, typeId));
    }

    private ProjectType requireEnabledType(Long typeId, Long orgId) {
        ProjectType projectType = projectTypeMapper.selectById(typeId);
        if (projectType == null || !projectType.getOrgId().equals(orgId)
                || projectType.getStatus() != Status.ENABLED) {
            throw new AppException(ResultCode.PARAM_ERROR, "企划类型不存在或已禁用");
        }
        return projectType;
    }
}
