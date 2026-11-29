package online.longlian.app.service.orgadmin.file.impl;

import lombok.RequiredArgsConstructor;
import online.longlian.app.pojo.bo.project.ProjectAttachmentDownloadResultBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileDiscardParamsBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileDownloadParamsBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileEntriesResultBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileExpansionParamsBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileExpansionResultBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileListParamsBO;
import online.longlian.app.service.orgadmin.file.OrgFileService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 组织文件服务门面：将浏览、下载展开与弃置职责分别委托给同包协作类。
 */
@Service
@RequiredArgsConstructor
public class OrgFileServiceImpl implements OrgFileService {

    private final OrgFileBrowseHandler browseHandler;
    private final OrgFileDownloadHandler downloadHandler;
    private final OrgFileDiscardHandler discardHandler;

    @Override
    public OrgFileEntriesResultBO list(OrgFileListParamsBO params) {
        return browseHandler.list(params);
    }

    @Override
    public ProjectAttachmentDownloadResultBO download(OrgFileDownloadParamsBO params) {
        return downloadHandler.download(params);
    }

    @Override
    public OrgFileExpansionResultBO expand(OrgFileExpansionParamsBO params) {
        return downloadHandler.expand(params);
    }

    @Override
    @Transactional
    public void discard(OrgFileDiscardParamsBO params) {
        discardHandler.discard(params);
    }
}
