package online.longlian.app.controller.open;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.mapper.OpenApiKeyMapper;
import online.longlian.app.mapper.OrganizationMapper;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.entity.OpenApiKey;
import online.longlian.app.pojo.entity.Organization;
import online.longlian.app.pojo.entity.User;
import online.longlian.app.pojo.vo.open.OpenMeVO;
import online.longlian.app.service.project.PlanningAccessPolicy;
import org.springframework.stereotype.Service;

/**
 * 开放面当前密钥身份自省查询。
 */
@Service
@RequiredArgsConstructor
public class OpenMeService {

    private final UserMapper userMapper;
    private final OrganizationMapper organizationMapper;
    private final OpenApiKeyMapper openApiKeyMapper;
    private final PlanningAccessPolicy planningAccessPolicy;

    public OpenMeVO getMe(OpenApiPrincipal principal) {
        User user = userMapper.selectById(principal.userId());
        Organization org = organizationMapper.selectById(principal.orgId());
        OpenApiKey key = openApiKeyMapper.selectById(principal.keyId());
        if (user == null || org == null || key == null) {
            throw new AppException(ResultCode.UNAUTHORIZED, "密钥无效或已吊销");
        }
        boolean hasPlanningOverride = planningAccessPolicy.hasPlanningOverride(
                principal.orgId(), principal.userId());
        return new OpenMeVO(
                user.getId(),
                user.getUsername(),
                user.getNickname(),
                org.getId(),
                org.getName(),
                key.getId(),
                key.getName(),
                hasPlanningOverride);
    }
}
