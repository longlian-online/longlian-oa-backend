package online.longlian.app.pojo.bo.workflow.item;

import java.util.List;

public record ItemCreateResultBO(Long id, List<ItemCreatedNodeResultBO> nodes) {
}
