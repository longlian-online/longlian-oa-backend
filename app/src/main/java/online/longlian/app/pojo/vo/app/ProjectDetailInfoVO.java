package online.longlian.app.pojo.vo.app;

import online.longlian.app.common.annotation.JsonLongIdString;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import online.longlian.common.enumeration.ProjectStatus;

import java.time.LocalDateTime;

@Data
@Schema(description = "企划详情")
public class ProjectDetailInfoVO {

    @JsonLongIdString
    @Schema(type = "string", description = "企划ID")
    private Long id;

    @Schema(description = "企划主标题")
    private String title;

    @Schema(description = "企划别名")
    private String alias;

    @Schema(description = "封面图片URL")
    private String coverUrl;

    @Schema(description = "缩略图URL")
    private String thumbnailUrl;

    @Schema(description = "企划类型名称")
    private String typeName;

    @Schema(description = "扩展信息(JSON对象字符串，包含 tags 数组，每项含 key 及可选的 value、color；value 缺失或为空串表示单键标签，color 为 blue、green、amber、rose、violet 之一。可选 fields 数组，每项含 name 与 value；按保存顺序原样返回)")
    private String metadata;

    @Schema(description = "企划简介")
    private String description;

    @Schema(description = "企划状态")
    private ProjectStatus status;

    @Schema(description = "整体进度百分比（0-100，基于已完成任务实例数/总任务实例数）")
    private Integer progressPercent;

    @Schema(description = "待提交任务数（CLAIMED 状态：已接取但未提交）")
    private Integer claimedTaskCount;

    @Schema(description = "待接取任务数（PENDING 状态：可领取）")
    private Integer pendingTaskCount;

    @Schema(description = "当前用户是否已将该企划添加到工坊")
    private Boolean inWorkshop;

    @JsonLongIdString
    @Schema(type = "string", description = "当前企划负责人ID")
    private Long leaderId;

    @Schema(description = "当前用户是否是该企划的创建者")
    private Boolean isCreator;

    @Schema(description = "当前用户是否是该企划的负责人")
    private Boolean isLeader;

    @Schema(description = "当前用户是否是该企划的维护者")
    private Boolean isMaintainer;

    @Schema(description = "当前用户是否可执行企划日常维护操作。企划负责人、企划维护者以及具备企划代管权限的成员为 true")
    private Boolean canManage;

    @Schema(description = "当前用户是否可执行企划主权管理操作（删除企划、转移负责人、管理维护者）。仅企划负责人及具备企划代管权限的成员为 true")
    private Boolean canAdminister;

    @Schema(description = "企划下是否仍有项目。为 true 时负责人不能删除该企划")
    private Boolean hasItems;

    @Schema(description = "创建时间")
    private LocalDateTime createdAt;
}
