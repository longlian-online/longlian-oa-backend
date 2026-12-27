package online.longlian.app.controller.open;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.util.OpenCursorCodec;
import online.longlian.app.common.util.OpenQuerySupport;
import online.longlian.app.pojo.bo.open.OpenCursorBO;
import online.longlian.app.pojo.bo.project.ProjectMemberKeysetItemBO;
import online.longlian.app.pojo.bo.project.ProjectMemberKeysetParamsBO;
import online.longlian.app.pojo.bo.project.ProjectMemberKeysetResultBO;
import online.longlian.app.pojo.dto.open.OpenProjectMemberListDTO;
import online.longlian.app.pojo.vo.open.OpenPageVO;
import online.longlian.app.pojo.vo.open.OpenProjectMemberVO;
import online.longlian.app.service.project.ProjectService;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 开放面企划成员查询。
 * 跨模块只读（standard #9）：开放面是跨领域的查询域，键集游标在本域编码，
 * 成员口径（可见性、过滤、统计）全部走企划域 {@link ProjectService}，本域不写业务表。
 */
@Service
@RequiredArgsConstructor
public class OpenProjectMemberService {

    private final ProjectService projectService;

    public OpenPageVO<OpenProjectMemberVO> listProjectMembers(
            Long projectId, Long orgId, OpenProjectMemberListDTO dto) {
        OpenCursorBO cursor = OpenQuerySupport.parseCursor(dto.getCursor());
        int limit = OpenQuerySupport.resolveLimit(dto.getLimit());
        Long afterUserId = cursor == null ? null : cursor.afterId();
        ProjectMemberKeysetResultBO page = projectService.getProjectMembersKeyset(
                new ProjectMemberKeysetParamsBO(projectId, orgId, afterUserId, limit));
        List<OpenProjectMemberVO> items = page.list().stream()
                .map(this::toVO)
                .toList();
        if (!page.hasMore() || page.lastUserId() == null) {
            return new OpenPageVO<>(items, null, false);
        }
        // 成员按 userId 键集，游标不带时间分量
        String nextCursor = OpenCursorCodec.encode(new OpenCursorBO(page.lastUserId(), null));
        return new OpenPageVO<>(items, nextCursor, true);
    }

    private OpenProjectMemberVO toVO(ProjectMemberKeysetItemBO item) {
        OpenProjectMemberVO vo = new OpenProjectMemberVO();
        vo.setUserId(item.userId());
        vo.setNickname(item.nickname());
        vo.setJoinedAt(item.joinedAt());
        vo.setCreator(item.creator());
        vo.setLeader(item.leader());
        vo.setMaintainer(item.maintainer());
        vo.setCompletedCount(item.completedCount());
        vo.setLastSubmittedAt(item.lastSubmittedAt());
        return vo;
    }
}
