package online.longlian.app.pojo.bo.workflow.basetask;

import online.longlian.common.enumeration.Status;

public record BaseTaskOptionResultBO(
        Long id,
        String name,
        String icon,
        String color,
        String description,
        Status status) {
}
