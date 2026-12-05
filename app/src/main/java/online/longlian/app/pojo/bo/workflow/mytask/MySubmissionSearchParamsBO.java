package online.longlian.app.pojo.bo.workflow.mytask;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class MySubmissionSearchParamsBO {

    private final Long userId;
    private final Long orgId;
    private final Integer statusCode;
    private final String matchPattern;
    private final boolean desc;
}
