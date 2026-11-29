package online.longlian.app.service.orgadmin.file;

import online.longlian.app.pojo.bo.project.ProjectAttachmentDownloadResultBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileDiscardParamsBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileDownloadParamsBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileEntriesResultBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileExpansionParamsBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileExpansionResultBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileListParamsBO;

public interface OrgFileService {
    int PAGE_SIZE = 50;

    OrgFileEntriesResultBO list(OrgFileListParamsBO params);

    ProjectAttachmentDownloadResultBO download(OrgFileDownloadParamsBO params);

    OrgFileExpansionResultBO expand(OrgFileExpansionParamsBO params);

    void discard(OrgFileDiscardParamsBO params);
}
