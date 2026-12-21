package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;
import online.longlian.app.common.enumeration.WorkshopBlockerType;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口工坊阻塞追踪响应")
public class OpenWorkshopBlockerPageVO {

    @Schema(description = "当前密钥用户是否有权切换至全组织视角（scope=ORG）")
    private boolean canViewOrg;

    @Schema(description = "阻塞项目四类汇总计数")
    private SummaryVO summary;

    @Schema(description = "匹配的阻塞企划总数")
    private long total;

    @Schema(description = "当前页阻塞企划列表")
    private List<ProjectVO> list;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "工坊阻塞汇总")
    public static class SummaryVO {

        @Schema(description = "全部阻塞项目数")
        private int allItemCount;

        @Schema(description = "存在无人接取槽位的项目数")
        private int unclaimedItemCount;

        @Schema(description = "存在已接取未提交槽位的项目数")
        private int claimedStaleItemCount;

        @Schema(description = "全部节点已完成待标记完成的项目数")
        private int readyToCompleteItemCount;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "阻塞企划分组")
    public static class ProjectVO {

        @JsonLongIdString
        @Schema(type = "string", description = "企划ID")
        private Long projectId;

        @Schema(description = "企划标题")
        private String title;

        @Schema(description = "企划类型名称")
        private String typeName;

        @Schema(description = "缩略图短期读取链接")
        private String thumbnailUrl;

        @JsonLongIdString
        @Schema(type = "string", description = "当前企划负责人用户ID")
        private Long leaderId;

        @Schema(description = "当前企划负责人昵称")
        private String leaderNickname;

        @Schema(description = "该企划是否由当前密钥用户担任负责人")
        private boolean mine;

        @Schema(description = "该企划内最长阻塞小时数")
        private long maxStaleHours;

        @Schema(description = "该企划内最长阻塞天数")
        private int maxStaleDays;

        @Schema(description = "阻塞项目列表")
        private List<ItemVO> items;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "阻塞项目明细")
    public static class ItemVO {

        @JsonLongIdString
        @Schema(type = "string", description = "项目ID")
        private Long itemId;

        @Schema(description = "项目标题")
        private String itemTitle;

        @Schema(description = "当前推进阶段序号（从 1 开始）")
        private int stageIndex;

        @Schema(description = "总阶段数")
        private int stageTotal;

        @Schema(description = "当前阶段已完成节点数")
        private int stageCompletedCount;

        @Schema(description = "当前阶段总节点数")
        private int stageNodeCount;

        @Schema(description = "是否全部任务节点均已完成（待标记项目完成）")
        private boolean allCompleted;

        @Schema(description = "该项目内最长阻塞小时数")
        private long maxStaleHours;

        @Schema(description = "该项目内最长阻塞天数")
        private int maxStaleDays;

        @Schema(description = "当前阶段阻塞槽位列表（allCompleted=true 时为空列表）")
        private List<SlotVO> slots;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "阻塞任务槽位明细")
    public static class SlotVO {

        @JsonLongIdString
        @Schema(type = "string", description = "任务实例ID")
        private Long instanceId;

        @Schema(description = "阻塞类型：UNCLAIMED / CLAIMED_STALE")
        private WorkshopBlockerType kind;

        @Schema(description = "任务节点名称")
        private String nodeName;

        @Schema(description = "同阶段槽位序号")
        private Integer slotIndex;

        @Schema(description = "同阶段槽位总数")
        private Integer slotTotal;

        @Schema(description = "同名任务跨阶段位次")
        private Integer serialStep;

        @JsonLongIdString
        @Schema(type = "string", description = "接取人用户ID（未接取为空）")
        private Long assigneeId;

        @Schema(description = "接取人昵称（未接取为空）")
        private String assigneeNickname;

        @Schema(description = "进入当前阻塞状态的起始时间")
        private LocalDateTime blockedSince;

        @Schema(description = "已停留小时数")
        private long staleHours;

        @Schema(description = "已停留天数")
        private int staleDays;

        @Schema(description = "当前接取周期内是否曾被打回")
        private boolean wasRejected;

        @Schema(description = "接取人最近一次保存草稿时间，未暂存为空")
        private LocalDateTime draftUpdatedAt;
    }
}
