package online.longlian.app.usecase.workshop;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.util.PageResults;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.project.workshop.WorkshopListParamsBO;
import online.longlian.app.pojo.bo.project.workshop.WorkshopProjectInfoResultBO;
import online.longlian.app.pojo.entity.Project;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ProjectWorkshopService {

    private final ProjectMapper projectMapper;
    private final WorkshopQueryBuilder workshopQueryBuilder;
    private final WorkshopAssembler workshopAssembler;
    private final WorkshopProjectHandler workshopProjectHandler;

    public PageResultBO<WorkshopProjectInfoResultBO> getMyWorkshopList(WorkshopListParamsBO params) {
        Long typeId = workshopProjectHandler.resolveTypeId(params.getOrgId(), params.getProjectType());

        Page<Project> page = new Page<>(params.getPage().getPageNum(), params.getPage().getPageSize());
        LambdaQueryWrapper<Project> queryWrapper = workshopQueryBuilder.buildWorkshopProjectQuery(params, typeId);
        Page<Project> projectPage = projectMapper.selectPage(page, queryWrapper);
        return PageResults.fromBatch(projectPage, workshopAssembler::assembleProjectList);
    }

}
