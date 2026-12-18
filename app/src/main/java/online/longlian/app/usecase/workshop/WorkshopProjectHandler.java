package online.longlian.app.usecase.workshop;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.ProjectTypeMapper;
import online.longlian.app.pojo.entity.ProjectType;
import online.longlian.common.enumeration.Status;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
@RequiredArgsConstructor
class WorkshopProjectHandler {

    private final ProjectTypeMapper projectTypeMapper;

    public Long resolveTypeId(Long orgId, String projectTypeName) {
        if (!StringUtils.hasText(projectTypeName)) {
            return null;
        }
        ProjectType projectType = projectTypeMapper.selectOne(
                new LambdaQueryWrapper<ProjectType>()
                        .eq(ProjectType::getOrgId, orgId)
                        .eq(ProjectType::getName, projectTypeName.trim())
                        .eq(ProjectType::getStatus, Status.ENABLED)
                        .last("LIMIT 1"));
        if (projectType == null) {
            throw new AppException(ResultCode.PARAM_ERROR, "企划类型不存在或已禁用");
        }
        return projectType.getId();
    }

    public Long requireEnabledTypeId(Long orgId, Long typeId) {
        ProjectType projectType = projectTypeMapper.selectOne(
                new LambdaQueryWrapper<ProjectType>()
                        .eq(ProjectType::getId, typeId)
                        .eq(ProjectType::getOrgId, orgId)
                        .eq(ProjectType::getStatus, Status.ENABLED)
                        .last("LIMIT 1"));
        if (projectType == null) {
            throw new AppException(ResultCode.PARAM_ERROR, "企划类型不存在或已禁用");
        }
        return projectType.getId();
    }
}
