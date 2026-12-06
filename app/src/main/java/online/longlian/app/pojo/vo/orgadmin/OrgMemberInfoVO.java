package online.longlian.app.pojo.vo.orgadmin;

import online.longlian.app.common.annotation.JsonLongIdString;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import online.longlian.common.enumeration.Status;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Schema(description = "组员信息")
public class OrgMemberInfoVO {

    @JsonLongIdString
    @Schema(type = "string", description = "成员ID")
    private Long id;

    @JsonLongIdString
    @Schema(type = "string", description = "用户ID")
    private Long userId;

    @Schema(description = "昵称")
    private String nickname;

    @Schema(description = "组织内 Staff 署名")
    private String staffName;

    @Schema(description = "用户名")
    private String username;

    @Schema(description = "头像URL")
    private String avatarUrl;

    @Schema(description = "入组时间")
    private LocalDateTime joinedAt;

    @Schema(description = "上次提交任务时间")
    private LocalDateTime lastSubmittedAt;

    @Schema(description = "任务提交总数")
    private Integer submitCount;

    @Schema(description = "当前接取的任务数")
    private Integer claimedTaskCount;

    @Schema(description = "组织内基础身份：ORG_OWNER-所有者，ORG_USER-普通成员")
    private String orgRole;

    @Schema(description = "成员绑定的自定义组织角色列表")
    private List<OrgRoleBriefVO> roles;

    @Schema(description = "成员状态：ENABLED-启用，DISABLED-禁用")
    private Status status;
}
