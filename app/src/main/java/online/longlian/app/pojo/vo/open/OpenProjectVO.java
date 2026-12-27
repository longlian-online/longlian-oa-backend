package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import online.longlian.app.common.annotation.JsonLongIdString;
import online.longlian.common.enumeration.ProjectStatus;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Schema(description = "开放接口企划条目")
public class OpenProjectVO {

    @JsonLongIdString
    @Schema(type = "string", description = "企划ID")
    private Long id;

    @Schema(description = "标题")
    private String title;

    @Schema(description = "别名")
    private String alias;

    @Schema(description = "简介")
    private String description;

    @Schema(description = "封面读取链接，按次签发，短期有效")
    private String coverUrl;

    @Schema(description = "缩略图读取链接，按次签发，短期有效")
    private String thumbnailUrl;

    @JsonLongIdString
    @Schema(type = "string", description = "企划类型ID")
    private Long typeId;

    @Schema(description = "企划类型名称")
    private String typeName;

    @Schema(description = "状态：进行中/已完成/已归档")
    private ProjectStatus status;

    @JsonLongIdString
    @Schema(type = "string", description = "当前企划负责人用户ID")
    private Long leaderId;

    @Schema(description = "当前企划负责人昵称")
    private String leaderNickname;

    @Schema(description = "当前密钥用户是否为企划创建人")
    private boolean creator;

    @Schema(description = "当前密钥用户是否为企划当前负责人")
    private boolean leader;

    @Schema(description = "当前密钥用户是否为企划维护者")
    private boolean maintainer;

    @Schema(description = "当前密钥用户是否具有该企划的日常维护权（企划负责人、维护者或具备企划代管权限）")
    private boolean canManage;

    @Schema(description = "当前密钥用户是否具有该企划的主权管理权（删除企划、转移负责人、管理维护者；不含普通维护者）")
    private boolean canAdminister;

    @Schema(description = "结构化企划标签列表")
    private List<OpenProjectTagVO> tags;

    @Schema(description = "结构化企划自定义字段列表")
    private List<OpenProjectCustomFieldVO> customFields;

    @Schema(description = "创建时间")
    private LocalDateTime createdAt;

    @Schema(description = "更新时间，作为增量拉取依据")
    private LocalDateTime updatedAt;
}
