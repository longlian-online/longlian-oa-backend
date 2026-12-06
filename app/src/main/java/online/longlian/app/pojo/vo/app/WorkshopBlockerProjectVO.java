package online.longlian.app.pojo.vo.app;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "按企划分组的阻塞项目")
public class WorkshopBlockerProjectVO {

    @JsonLongIdString
    @Schema(description = "企划ID")
    private Long projectId;

    @Schema(description = "企划名称")
    private String title;

    @Schema(description = "企划类型名称")
    private String typeName;

    @Schema(description = "企划缩略图（144x144）")
    private String thumbnailUrl;

    @JsonLongIdString
    @Schema(description = "企划负责人ID")
    private Long leaderId;

    @Schema(description = "企划负责人昵称")
    private String leaderNickname;

    @Schema(description = "企划负责人头像（64x64）")
    private String leaderAvatarUrl;

    @Schema(description = "当前用户是否为该企划负责人")
    private boolean mine;

    @Schema(description = "组内最长停留小时数")
    private long maxStaleHours;

    @Schema(description = "组内最长停留天数")
    private int maxStaleDays;

    @Schema(description = "该企划下命中的阻塞项目列表")
    private List<WorkshopBlockerItemVO> items;
}
