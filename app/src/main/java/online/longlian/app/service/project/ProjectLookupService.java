package online.longlian.app.service.project;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.util.PageResults;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.project.ProjectLookupParamsBO;
import online.longlian.app.pojo.bo.project.ProjectLookupResultBO;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ProjectLookupService {

    private final ProjectMapper projectMapper;

    public PageResultBO<ProjectLookupResultBO> lookup(ProjectLookupParamsBO params) {
        List<String> patterns = StringUtils.hasText(params.keyword())
                ? ProjectSearchSupport.buildMatchPatterns(params.keyword().strip()) : List.of();
        Page<ProjectLookupResultBO> page = new Page<>(params.page().getPageNum(), params.page().getPageSize());
        return PageResults.from(projectMapper.selectLookupPage(page, params, patterns));
    }
}
