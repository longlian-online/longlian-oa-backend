package online.longlian.app.controller.open;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.util.OpenCursorCodec;
import online.longlian.app.common.util.OpenQuerySupport;
import online.longlian.app.infra.event.DomainEventPayloads;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.app.mapper.ProjectMaintainerMapper;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.mapper.ProjectTypeMapper;
import online.longlian.app.pojo.bo.common.ResourceReadUrlGetResultBO;
import online.longlian.app.pojo.bo.common.UserSummaryBO;
import online.longlian.app.pojo.bo.open.OpenCursorBO;
import online.longlian.app.pojo.dto.open.OpenProjectListDTO;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.ProjectType;
import online.longlian.app.pojo.vo.open.OpenPageVO;
import online.longlian.app.pojo.vo.open.OpenProjectCustomFieldVO;
import online.longlian.app.pojo.vo.open.OpenProjectTagVO;
import online.longlian.app.pojo.vo.open.OpenProjectVO;
import online.longlian.app.service.project.PlanningAccessPolicy;
import online.longlian.app.service.project.ProjectMetadataCodec;
import online.longlian.app.service.project.ProjectSearchSupport;
import online.longlian.app.service.user.UserSummaryResolver;
import online.longlian.common.enumeration.Status;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 开放面企划查询。
 * 跨模块只读（standard #9）：开放面是跨领域的查询域，复用各领域实体做键集分页；
 * 业务规则（写入、状态流转）一律走各领域 Service，本域不写业务表。
 * 键集分页无法用 Page 插件表达，用 LIMIT 取 limit+1 判定 hasMore。
 */
@Service
@RequiredArgsConstructor
public class OpenProjectService {

    /** 业务时钟与库内时间一致，游标毫秒值按此时区换算。 */
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    private final ProjectMapper projectMapper;
    private final ProjectMaintainerMapper projectMaintainerMapper;
    private final ResourceService resourceService;
    private final ProjectTypeMapper projectTypeMapper;
    private final UserSummaryResolver userSummaryResolver;
    private final PlanningAccessPolicy planningAccessPolicy;

    public OpenPageVO<OpenProjectVO> listProjects(Long userId, Long orgId, OpenProjectListDTO dto) {
        int limit = OpenQuerySupport.resolveLimit(dto.getLimit());
        OpenCursorBO cursor = OpenQuerySupport.parseCursor(dto.getCursor());
        LocalDateTime updatedSince = OpenQuerySupport.parseUpdatedSince(dto.getUpdatedSince());
        LambdaQueryWrapper<Project> wrapper = new LambdaQueryWrapper<Project>()
                .eq(Project::getOrgId, orgId)
                .eq(Project::getResourceStatus, Status.ENABLED)
                .orderByAsc(Project::getUpdatedAt)
                .orderByAsc(Project::getId)
                .last("LIMIT " + (limit + 1));
        if (StringUtils.hasText(dto.getKeyword())) {
            applyKeywordFilter(wrapper, dto.getKeyword().trim());
        }
        if (dto.getStatus() != null) {
            wrapper.eq(Project::getStatus, dto.getStatus());
        }
        if (dto.getTypeId() != null) {
            wrapper.eq(Project::getTypeId, dto.getTypeId());
        }
        if (Boolean.TRUE.equals(dto.getOnlyLeader())) {
            wrapper.eq(Project::getLeaderId, userId);
        }
        if (Boolean.TRUE.equals(dto.getInWorkshop())) {
            wrapper.apply("id IN (SELECT pw.project_id FROM project_workshop pw "
                    + "WHERE pw.user_id = {0} AND pw.deleted_at IS NULL)", userId);
        } else if (Boolean.FALSE.equals(dto.getInWorkshop())) {
            wrapper.apply("id NOT IN (SELECT pw.project_id FROM project_workshop pw "
                    + "WHERE pw.user_id = {0} AND pw.deleted_at IS NULL)", userId);
        }
        if (updatedSince != null) {
            wrapper.ge(Project::getUpdatedAt, updatedSince);
        }
        if (cursor != null) {
            LocalDateTime cursorTime = toDateTime(cursor.afterUpdatedAtMillis());
            wrapper.and(w -> w.gt(Project::getUpdatedAt, cursorTime)
                    .or(inner -> inner.eq(Project::getUpdatedAt, cursorTime)
                            .gt(Project::getId, cursor.afterId())));
        }
        List<Project> rows = projectMapper.selectList(wrapper);
        boolean hasMore = rows.size() > limit;
        if (hasMore) {
            rows = rows.subList(0, limit);
        }
        if (rows.isEmpty()) {
            return new OpenPageVO<>(List.of(), null, false);
        }
        List<OpenProjectVO> items = assembleProjectVOs(rows, userId, orgId);
        if (!hasMore) {
            return new OpenPageVO<>(items, null, false);
        }
        Project last = rows.get(rows.size() - 1);
        String nextCursor = OpenCursorCodec.encode(
                new OpenCursorBO(last.getId(), toMillis(last.getUpdatedAt())));
        return new OpenPageVO<>(items, nextCursor, true);
    }

    public List<OpenProjectVO> assembleProjectVOs(List<Project> rows, Long userId, Long orgId) {
        Map<Long, String> readUrls = batchReadUrls(rows);
        Map<Long, String> typeNames = batchTypeNames(rows);
        Map<Long, String> leaderNicknames = batchLeaderNicknames(rows);
        // 整页仅检查一次组织级企划代管权与维护者集合，避免逐条查询
        List<Long> projectIds = rows.stream().map(Project::getId).toList();
        java.util.Set<Long> maintainerProjectIds = projectMaintainerMapper.findProjectIdsByOrgAndUser(orgId, userId, projectIds);
        boolean hasPlanningOverride = rows.stream().anyMatch(project -> !Objects.equals(project.getLeaderId(), userId))
                && planningAccessPolicy.hasPlanningOverride(orgId, userId);
        return rows.stream()
                .map(project -> toVO(project, readUrls, typeNames, leaderNicknames, userId,
                        maintainerProjectIds.contains(project.getId()), hasPlanningOverride))
                .toList();
    }

    private void applyKeywordFilter(LambdaQueryWrapper<Project> wrapper, String keyword) {
        List<String> variants = ProjectSearchSupport.keywordVariants(keyword);
        wrapper.and(w -> {
            for (int i = 0; i < variants.size(); i++) {
                String likePattern = "%" + ProjectSearchSupport.escapeLike(variants.get(i)) + "%";
                if (i > 0) {
                    w.or();
                }
                w.nested(inner -> inner
                        .apply("title LIKE {0} ESCAPE '!'", likePattern)
                        .or()
                        .apply("alias LIKE {0} ESCAPE '!'", likePattern)
                        .or()
                        .apply("JSON_SEARCH(metadata COLLATE utf8mb4_unicode_520_ci, 'one', {0}, '!', "
                                + "'$.tags[*].key', '$.tags[*].value', "
                                + "'$.fields[*].name', '$.fields[*].value') IS NOT NULL", likePattern));
            }
        });
    }

    private Map<Long, String> batchTypeNames(List<Project> rows) {
        List<Long> typeIds = rows.stream()
                .map(Project::getTypeId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (typeIds.isEmpty()) {
            return Map.of();
        }
        return projectTypeMapper.selectBatchIds(typeIds).stream()
                .filter(Objects::nonNull)
                .collect(Collectors.toMap(ProjectType::getId, ProjectType::getName, (a, b) -> a));
    }

    private Map<Long, String> batchLeaderNicknames(List<Project> rows) {
        List<Long> leaderIds = rows.stream()
                .map(Project::getLeaderId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (leaderIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, UserSummaryBO> summaries = userSummaryResolver.resolveByIds(leaderIds);
        Map<Long, String> result = new HashMap<>();
        summaries.forEach((id, summary) -> {
            if (summary != null) {
                result.put(id, DomainEventPayloads.normalizeNickname(summary.nickname()));
            }
        });
        return result;
    }

    private LocalDateTime toDateTime(Long epochMillis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), BUSINESS_ZONE);
    }

    private long toMillis(LocalDateTime time) {
        return time.atZone(BUSINESS_ZONE).toInstant().toEpochMilli();
    }

    private Map<Long, String> batchReadUrls(List<Project> rows) {
        List<Long> fileIds = rows.stream()
                .flatMap(project -> java.util.Arrays.asList(project.getCoverFileId(), project.getThumbnailFileId()).stream())
                .filter(Objects::nonNull)
                .filter(id -> id > 0)
                .distinct()
                .toList();
        if (fileIds.isEmpty()) {
            // 必须用 HashMap：封面/缩略图为 null 时 get(null) 不能抛 NPE
            return new HashMap<>();
        }
        Map<Long, ResourceReadUrlGetResultBO> urls = resourceService.getResourceReadUrls(fileIds);
        Map<Long, String> result = new HashMap<>();
        urls.forEach((id, bo) -> {
            if (bo != null) {
                result.put(id, bo.getUrl());
            }
        });
        return result;
    }

    private OpenProjectVO toVO(Project project,
                               Map<Long, String> readUrls,
                               Map<Long, String> typeNames,
                               Map<Long, String> leaderNicknames,
                               Long userId,
                               boolean isMaintainer,
                               boolean hasPlanningOverride) {
        ProjectMetadataCodec.ParsedMetadata parsed = ProjectMetadataCodec.parse(project.getMetadata());
        OpenProjectVO vo = new OpenProjectVO();
        vo.setId(project.getId());
        vo.setTitle(project.getTitle());
        vo.setAlias(project.getAlias());
        vo.setDescription(project.getDescription());
        vo.setCoverUrl(readUrls.get(project.getCoverFileId()));
        vo.setThumbnailUrl(readUrls.get(project.getThumbnailFileId()));
        vo.setTypeId(project.getTypeId());
        vo.setTypeName(project.getTypeId() == null ? null : typeNames.get(project.getTypeId()));
        vo.setStatus(project.getStatus());
        vo.setLeaderId(project.getLeaderId());
        vo.setLeaderNickname(project.getLeaderId() == null ? null : leaderNicknames.get(project.getLeaderId()));
        boolean isLeader = Objects.equals(project.getLeaderId(), userId);
        boolean effectiveMaintainer = !isLeader && isMaintainer;
        vo.setCreator(Objects.equals(project.getCreatorId(), userId));
        vo.setLeader(isLeader);
        vo.setMaintainer(effectiveMaintainer);
        vo.setCanManage(isLeader || effectiveMaintainer || hasPlanningOverride);
        vo.setCanAdminister(isLeader || hasPlanningOverride);
        vo.setTags(parsed.tags().stream()
                .map(tag -> new OpenProjectTagVO(tag.key(), tag.value(), tag.color()))
                .toList());
        vo.setCustomFields(parsed.customFields().stream()
                .map(field -> new OpenProjectCustomFieldVO(field.name(), field.value()))
                .toList());
        vo.setCreatedAt(project.getCreatedAt());
        vo.setUpdatedAt(project.getUpdatedAt());
        return vo;
    }
}
