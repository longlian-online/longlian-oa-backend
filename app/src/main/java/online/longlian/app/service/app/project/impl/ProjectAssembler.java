package online.longlian.app.service.app.project.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.mapper.OrganizationMemberMapper;
import online.longlian.app.mapper.ProjectTypeMapper;
import online.longlian.app.pojo.bo.app.project.ProjectListResultBO;
import online.longlian.app.pojo.bo.common.UserSummaryBO;
import online.longlian.app.pojo.entity.OrganizationMember;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.ProjectType;
import online.longlian.app.service.app.user.UserSummaryResolver;
import online.longlian.app.service.resource.ImageResizePreset;
import online.longlian.app.service.resource.ResourceService;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class ProjectAssembler {

    private final ProjectTypeMapper projectTypeMapper;
    private final UserSummaryResolver userSummaryResolver;
    private final OrganizationMemberMapper organizationMemberMapper;
    private final ResourceService resourceService;

    public List<ProjectListResultBO> assembleList(List<Project> projects, Long orgId) {
        if (projects.isEmpty()) {
            return Collections.emptyList();
        }

        List<Long> typeIds = projects.stream().map(Project::getTypeId).distinct().toList();
        Map<Long, String> typeNameMap = projectTypeMapper.selectBatchIds(typeIds).stream()
                .collect(Collectors.toMap(ProjectType::getId, ProjectType::getName));

        List<Long> creatorIds = projects.stream().map(Project::getCreatorId).distinct().toList();
        Map<Long, UserSummaryBO> userMap = userSummaryResolver.resolveByIds(creatorIds);

        Map<Long, OrganizationMember> memberMap = organizationMemberMapper.selectList(
                new LambdaQueryWrapper<OrganizationMember>()
                        .select(OrganizationMember::getUserId, OrganizationMember::getLastSubmittedAt)
                        .eq(OrganizationMember::getOrgId, orgId)
                        .in(OrganizationMember::getUserId, creatorIds)
        ).stream().collect(Collectors.toMap(OrganizationMember::getUserId, Function.identity()));

        List<Long> coverFileIds = projects.stream()
                .map(Project::getCoverFileId).filter(id -> id != null && id > 0).distinct().toList();
        Map<Long, String> coverUrlMap = coverFileIds.isEmpty()
                ? Collections.emptyMap()
                : ImageResizePreset.COVER.apply(resourceService.getResourceReadUrls(coverFileIds));

        return projects.stream()
                .map(project -> {
                    UserSummaryBO creator = userMap.get(project.getCreatorId());
                    OrganizationMember member = memberMap.get(project.getCreatorId());
                    return ProjectListResultBO.builder()
                            .id(project.getId())
                            .title(project.getTitle())
                            .alias(project.getAlias())
                            .description(project.getDescription())
                            .coverUrl(coverUrlMap.get(project.getCoverFileId()))
                            .projectType(typeNameMap.get(project.getTypeId()))
                            .projectStatus(project.getStatus())
                            .metadata(project.getMetadata())
                            .creatorAvatarUrl(creator != null ? creator.avatarUrl() : null)
                            .creatorNickname(creator != null ? creator.nickname() : null)
                            .creatorLastSubmittedAt(member != null ? member.getLastSubmittedAt() : null)
                            .build();
                })
                .toList();
    }
}
