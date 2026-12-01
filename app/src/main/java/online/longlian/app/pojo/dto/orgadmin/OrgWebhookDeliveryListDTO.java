package online.longlian.app.pojo.dto.orgadmin;

import lombok.Data;
import lombok.EqualsAndHashCode;
import online.longlian.app.pojo.dto.common.PageRequestDTO;
import online.longlian.common.enumeration.WebhookDeliveryStatus;

@Data
@EqualsAndHashCode(callSuper = true)
public class OrgWebhookDeliveryListDTO extends PageRequestDTO {

    private WebhookDeliveryStatus status;

    private String eventType;
}
