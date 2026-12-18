package online.longlian.app.pojo.bo.workflow.basetask;

import online.longlian.app.pojo.bo.common.TaskFormFieldBO;
import online.longlian.common.enumeration.Status;

import java.util.List;

public record BaseTaskOptionResultBO(
        Long id,
        String name,
        String icon,
        String color,
        String description,
        Status status,
        List<TaskFormFieldBO> submitFields) {

    public BaseTaskOptionResultBO(
            Long id,
            String name,
            String icon,
            String color,
            String description,
            Status status) {
        this(id, name, icon, color, description, status, List.of());
    }
}
