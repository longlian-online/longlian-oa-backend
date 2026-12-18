package online.longlian.app.usecase.workshop;

import lombok.RequiredArgsConstructor;
import online.longlian.app.infra.storage.ImageResizePreset;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.app.mapper.TaskSubmissionMapper;
import online.longlian.app.pojo.bo.common.UserSummaryBO;
import online.longlian.app.pojo.bo.project.workshop.ProjectLatestSubmissionBO;
import online.longlian.app.pojo.bo.project.workshop.WorkshopProjectInfoResultBO;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.service.user.UserSummaryResolver;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
class WorkshopAssembler {

    private final UserSummaryResolver userSummaryResolver;
    private final ResourceService resourceService;
    private final TaskSubmissionMapper taskSubmissionMapper;

    public List<WorkshopProjectInfoResultBO> assembleProjectList(List<Project> projects) {
        if (projects.isEmpty()) {
            return Collections.emptyList();
        }

        Map<Long, ProjectLatestSubmissionBO> latestSubmissionMap = taskSubmissionMapper.selectLatestForProjects(
                        projects.stream().map(Project::getId).toList()).stream()
                .collect(Collectors.toMap(ProjectLatestSubmissionBO::getId, Function.identity()));

        List<Long> coverFileIds = projects.stream()
                .map(Project::getCoverFileId).filter(id -> id != null && id > 0).distinct().toList();
        Map<Long, String> coverUrlMap = coverFileIds.isEmpty()
                ? Collections.emptyMap()
                : resourceService.getResourceReadUrls(coverFileIds).entrySet().stream()
                        .collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().getUrl()));

        List<Long> thumbnailFileIds = projects.stream()
                .map(Project::getThumbnailFileId).filter(id -> id != null && id > 0).distinct().toList();
        Map<Long, String> thumbnailUrlMap = thumbnailFileIds.isEmpty()
                ? Collections.emptyMap()
                : ImageResizePreset.THUMBNAIL.apply(resourceService.getResourceReadUrls(thumbnailFileIds));

        List<Long> leaderIds = projects.stream().map(Project::getLeaderId).distinct().toList();
        Map<Long, UserSummaryBO> userMap = userSummaryResolver.resolveByIds(leaderIds);

        return projects.stream()
                .map(project -> {
                    UserSummaryBO leader = userMap.get(project.getLeaderId());
                    WorkshopProjectInfoResultBO projectInfoResultBO = new WorkshopProjectInfoResultBO();
                    projectInfoResultBO.setId(project.getId());
                    projectInfoResultBO.setTitle(project.getTitle());
                    projectInfoResultBO.setCoverUrl(coverUrlMap.get(project.getCoverFileId()));
                    projectInfoResultBO.setThumbnailUrl(thumbnailUrlMap.get(project.getThumbnailFileId()));
                    if (leader != null) {
                        projectInfoResultBO.setCreatorAvatarUrl(leader.avatarUrl());
                    }
                    ProjectLatestSubmissionBO latestSubmission = latestSubmissionMap.get(project.getId());
                    if (latestSubmission != null) {
                        projectInfoResultBO.setLastSubmitterUsername(latestSubmission.getLastSubmitterUsername());
                        projectInfoResultBO.setLastSubmitterAt(latestSubmission.getLastSubmitterAt());
                    }
                    return projectInfoResultBO;
                })
                .toList();
    }
}
