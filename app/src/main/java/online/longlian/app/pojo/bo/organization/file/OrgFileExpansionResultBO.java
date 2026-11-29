package online.longlian.app.pojo.bo.organization.file;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class OrgFileExpansionResultBO {
    private List<OrgFileBatchFileResultBO> files;
}
